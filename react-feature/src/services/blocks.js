import { useSyncExternalStore } from "react";
import api, { forgetCurrentUser } from "./AuthService";

// Who you've blocked. Filled from /user/me (AuthService calls rememberBlocked),
// kept up to date when you block or unblock, and read by anything that hides
// blocked people's posts, comments and messages.

let blocked = new Set();
const listeners = new Set();

function set(next) {
  blocked = next;
  listeners.forEach((listener) => listener());
}

/** From /user/me */
export function rememberBlocked(names) {
  if (!Array.isArray(names)) return;
  const same = names.length === blocked.size && names.every((n) => blocked.has(n));
  if (!same) set(new Set(names));
}

export const isBlocked = (userName) => Boolean(userName) && blocked.has(userName);

export async function blockUser(userName) {
  await api.post(`/blocks/${encodeURIComponent(userName)}`);
  set(new Set([...blocked, userName]));
  forgetCurrentUser(); // follow counts changed
}

export async function unblockUser(userName) {
  await api.delete(`/blocks/${encodeURIComponent(userName)}`);
  const next = new Set(blocked);
  next.delete(userName);
  set(next);
  forgetCurrentUser();
}

export const getBlockedList = () => api.get("/blocks").then((r) => r.data);

const subscribe = (listener) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

/** The Set of user names you've blocked; re-renders when it changes */
export function useBlocked() {
  return useSyncExternalStore(subscribe, () => blocked);
}
