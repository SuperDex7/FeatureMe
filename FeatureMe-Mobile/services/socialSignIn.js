// Sign in with Apple and Sign in with Google (iPhone). Apple's or Google's own sheet proves who
// it is; the server then logs them in, links it to their existing account (same email), or asks
// for a username first (app/choose-username.jsx).
//
// Both are native modules: they're loaded carefully so an older build without them (or the web
// build) just doesn't show the buttons instead of crashing.
import { useEffect, useState } from 'react';
import { Platform } from 'react-native';
import Constants from 'expo-constants';
import api, { errorMessage } from './api';
import { logInWithToken } from './session';

function load(name) {
  if (Platform.OS !== 'ios') return null;
  try {
    return name === 'apple' ? require('expo-apple-authentication') : require('@react-native-google-signin/google-signin');
  } catch {
    return null;
  }
}
export const AppleAuth = load('apple');
const GoogleAuth = load('google');

// Filled in app.json (extra.googleIosClientId) once it's made in Google Cloud; see app.config.js
const GOOGLE_IOS_CLIENT_ID = (Constants.expoConfig?.extra?.googleIosClientId || '').trim();
let googleReady = false;
function google() {
  if (!GoogleAuth || !GOOGLE_IOS_CLIENT_ID) return null;
  if (!googleReady) {
    GoogleAuth.GoogleSignin.configure({ iosClientId: GOOGLE_IOS_CLIENT_ID });
    googleReady = true;
  }
  return GoogleAuth;
}

/** Which buttons this phone can show: { apple, google } */
export function useSocialSignIn() {
  const [apple, setApple] = useState(false);
  useEffect(() => {
    if (!AppleAuth) return undefined;
    let alive = true;
    AppleAuth.isAvailableAsync().then((a) => alive && setApple(a)).catch(() => {});
    return () => { alive = false; };
  }, []);
  return { apple, google: Boolean(GoogleAuth && GOOGLE_IOS_CLIENT_ID) };
}

// ---- Asking Apple / Google ---------------------------------------------------

/** Apple's sheet: the body the server wants, or null if they cancelled */
async function askApple() {
  try {
    const c = await AppleAuth.signInAsync({
      requestedScopes: [AppleAuth.AppleAuthenticationScope.FULL_NAME, AppleAuth.AppleAuthenticationScope.EMAIL],
    });
    return {
      identityToken: c.identityToken,
      authorizationCode: c.authorizationCode,
      // Apple only shares the name the first time; used to suggest a username
      firstName: c.fullName?.givenName || undefined,
      lastName: c.fullName?.familyName || undefined,
    };
  } catch (error) {
    if (error?.code === 'ERR_REQUEST_CANCELED') return null;
    throw error;
  }
}

/** Google's sheet: the body the server wants, or null if they cancelled */
async function askGoogle() {
  const g = google();
  if (!g) throw new Error('Sign in with Google is not set up');
  try {
    const result = await g.GoogleSignin.signIn();
    if (result?.type !== 'success') return null;
    return {
      idToken: result.data?.idToken,
      firstName: result.data?.user?.givenName || undefined,
      lastName: result.data?.user?.familyName || undefined,
    };
  } catch (error) {
    if (error?.code === g.statusCodes.SIGN_IN_CANCELLED) return null;
    throw error;
  } finally {
    // FeatureMe keeps its own login; next time Google asks which account again
    g.GoogleSignin.signOut().catch(() => {});
  }
}

const ASK = { apple: askApple, google: askGoogle };
const NAME = { apple: 'Apple', google: 'Google' };

/**
 * Signs in (or up) with 'apple' or 'google'.
 * Returns { ok: true } (logged in), { cancelled: true }, { chooseUsername: { ticket, suggested } },
 * or { ok: false, error }.
 */
export async function socialSignIn(provider) {
  const failed = `Sign in with ${NAME[provider]} didn't work. Try again.`;
  let body;
  try {
    body = await ASK[provider]();
  } catch {
    return { ok: false, error: failed };
  }
  if (!body) return { cancelled: true };
  try {
    const { data } = await api.post(`/user/auth/${provider}`, body);
    if (data?.status === 'choose-username') {
      return { chooseUsername: { ticket: data.ticket, suggested: data.suggestedUserName || '' } };
    }
    return logInWithToken(data?.token);
  } catch (error) {
    return { ok: false, error: errorMessage(error, failed) };
  }
}

/** Finishes a new account with the username they picked, and logs in (before launch: { reserved: userName }) */
export async function finishSocialSignup(ticket, userName) {
  const { data } = await api.post('/user/auth/social/create', { ticket, userName: userName.trim() });
  if (data?.status === 'reserved') return { ok: true, reserved: data.username };
  return logInWithToken(data?.token);
}

// ---- Settings: ways to sign in -------------------------------------------

/** { apple, google, password, email } */
export const getSignInMethods = () => api.get('/user/sign-in-methods').then((r) => r.data || {});

/** Adds Apple or Google to the logged-in account. Returns the new methods, or null if they cancelled. */
export async function linkProvider(provider) {
  const body = await ASK[provider]();
  if (!body) return null;
  const { data } = await api.post(`/user/${provider}/link`, body);
  return data;
}

export const unlinkProvider = (provider) => api.delete(`/user/${provider}/link`).then((r) => r.data);
