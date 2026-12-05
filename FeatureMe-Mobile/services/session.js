// Who's logged in, shared by every screen. Replaces the old authService/AuthGuard/TokenValidator.
import { useSyncExternalStore } from 'react';
import { Alert } from 'react-native';
import api, { clearToken, getToken, onSessionEnded, saveToken, errorMessage } from './api';

// status: 'loading' (checking a saved login) | 'in' | 'out'
let state = { status: 'loading', user: null, blocked: new Set() };
const listeners = new Set();
const authListeners = new Set();

// Who the app is logged in as, for auth listeners: a user name, '?' (in, user not loaded yet) or null
const authKey = (s) => (s.status === 'in' ? s.user?.userName || '?' : null);

function setState(patch) {
  const before = authKey(state);
  state = { ...state, ...patch };
  listeners.forEach((l) => l());
  if (before !== authKey(state)) authListeners.forEach((l) => l(state));
}

const subscribe = (l) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
const getSnapshot = () => state;

export function useSession() {
  return useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
}
export const getSession = () => state;
export const currentUser = () => state.user;

/** Runs when someone logs in or out (used to start and stop live updates) */
export function onAuthChange(listener) {
  authListeners.add(listener);
  return () => authListeners.delete(listener);
}

function applyMe(user) {
  setState({ status: 'in', user, blocked: new Set(user.blocked || []) });
}

/** Loads /user/me. Returns the user, or null when logged out or banned. */
export async function refreshMe() {
  try {
    const { data } = await api.get('/user/me');
    if (!data || data.role === 'BANNED') {
      await clearToken();
      setState({ status: 'out', user: null, blocked: new Set() });
      return null;
    }
    applyMe(data);
    return data;
  } catch (error) {
    if (error.response?.status === 401 || error.response?.status === 403) {
      await clearToken();
      setState({ status: 'out', user: null, blocked: new Set() });
      return null;
    }
    // Offline or server trouble: keep the saved login and let screens retry
    if (state.status === 'loading') setState({ status: state.user ? 'in' : 'out' });
    throw error;
  }
}

/** On app start: is there a saved login that still works? */
export async function restoreSession() {
  const token = await getToken();
  if (!token) {
    setState({ status: 'out' });
    return;
  }
  try {
    await refreshMe();
  } catch {
    // Offline at start: let them in with what we know and retry later
    setState({ status: 'in' });
    setTimeout(() => refreshMe().catch(() => {}), 5000);
  }
}

/** Logs in. Returns { ok: true } or { ok: false, error } */
export async function logIn(username, password) {
  try {
    const { data } = await api.post('/user/auth/login', { username: username.trim(), password });
    if (!data?.token) return { ok: false, error: 'Login failed. Try again.' };
    await saveToken(data.token);
    const me = await refreshMe();
    if (!me) return { ok: false, error: 'This account is suspended.' };
    return { ok: true };
  } catch (error) {
    if (error.response?.status === 401) return { ok: false, error: 'Wrong username or password.' };
    if (error.response?.status === 403) return { ok: false, error: errorMessage(error, 'This account is locked.') };
    return { ok: false, error: errorMessage(error, 'Login failed. Try again.') };
  }
}

/** Logs in with a token the server already gave (Sign in with Apple). Returns { ok } or { ok: false, error } */
export async function logInWithToken(token) {
  if (!token) return { ok: false, error: 'Login failed. Try again.' };
  await saveToken(token);
  try {
    const me = await refreshMe();
    if (!me) return { ok: false, error: 'This account is suspended.' };
    return { ok: true };
  } catch (error) {
    return { ok: false, error: errorMessage(error, 'Login failed. Try again.') };
  }
}

// Run just before logging out, while the login still works (e.g. to stop this phone's pushes)
const logoutHooks = new Set();
export function beforeLogOut(hook) {
  logoutHooks.add(hook);
  return () => logoutHooks.delete(hook);
}

export async function logOut() {
  // Never let a slow hook keep someone from logging out
  const hooks = Promise.all([...logoutHooks].map((hook) => Promise.resolve().then(hook).catch(() => {})));
  await Promise.race([hooks, new Promise((resolve) => setTimeout(resolve, 4000))]);
  try {
    await api.post('/user/auth/logout');
  } catch {
    // Logging out locally is what matters
  }
  await clearToken();
  setState({ status: 'out', user: null, blocked: new Set() });
}

// The server stopped accepting the saved login
let promptShown = false;
onSessionEnded(() => {
  if (state.status !== 'in') return;
  setState({ status: 'out', user: null, blocked: new Set() });
  if (promptShown) return;
  promptShown = true;
  Alert.alert('You were logged out', 'Log in again to pick up where you left off.', [
    { text: 'OK', onPress: () => { promptShown = false; } },
  ]);
});

/** Patch the cached user after a change (e.g. profile edit) */
export function updateMe(patch) {
  if (state.user) setState({ user: { ...state.user, ...patch } });
}

// ---- Timeouts --------------------------------------------------------------

/** When a timeout ends, or null if not timed out */
export function timedOutUntil(user = state.user) {
  if (!user?.timedOutUntil) return null;
  const until = new Date(user.timedOutUntil);
  return until > new Date() ? until : null;
}

// ---- Blocking --------------------------------------------------------------

export function useBlocked() {
  return useSession().blocked;
}
export const isBlocked = (userName) => Boolean(userName) && state.blocked.has(userName);

export async function blockUser(userName) {
  await api.post(`/blocks/${encodeURIComponent(userName)}`);
  setState({ blocked: new Set([...state.blocked, userName]) });
  // Blocking unfollows both ways: reload counts
  refreshMe().catch(() => {});
}

export async function unblockUser(userName) {
  await api.delete(`/blocks/${encodeURIComponent(userName)}`);
  const next = new Set(state.blocked);
  next.delete(userName);
  setState({ blocked: next });
}

export const getBlockedList = () => api.get('/blocks').then((r) => r.data || []);
