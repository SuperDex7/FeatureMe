// Before launch (the server's LaunchGate) only admins and early-access accounts can use
// FeatureMe; everyone else sees the countdown on the welcome screen. The server decides,
// so the same app build opens by itself at the launch time: no update or new review.
import { useSyncExternalStore } from 'react';
import { AppState } from 'react-native';
import api from './api';

let state = { status: 'checking' }; // checking | open | closed
const listeners = new Set();
const set = (next) => {
  state = next;
  listeners.forEach((l) => l());
};

export async function checkLaunch() {
  try {
    const { data } = await api.get('/launch');
    if (data.open) return set({ status: 'open' });
    set({
      status: 'closed',
      launchAt: Date.parse(data.launchAt),
      // The server's clock, so a phone set to the wrong time doesn't change the countdown
      offset: Date.parse(data.now) - Date.now(),
    });
  } catch {
    // Can't tell (offline, or a server from after launch without this): don't lock anyone out
    if (state.status === 'checking') set({ status: 'open' });
  }
}

export function useLaunch() {
  return useSyncExternalStore(
    (l) => { listeners.add(l); return () => listeners.delete(l); },
    () => state,
    () => state,
  );
}

checkLaunch();
// Coming back to the app: it may have opened in the meantime
AppState.addEventListener('change', (next) => {
  if (next === 'active' && state.status !== 'open') checkLaunch();
});
