import { useEffect, useSyncExternalStore } from "react";
import api from "../services/AuthService";
import { startLiveUpdates } from "../services/liveUpdates";

const PAGE_SIZE = 20;

// One shared copy of your notifications for the whole page, so the header
// bell and the home dashboard show the same list and only load it once.
// Kept live over a WebSocket (services/liveUpdates.js), along with how many
// feature requests are waiting for you.
// hasMore is tracked from batch sizes; "Load more" asks for notifications
// older than the last one shown, so deleting one never shifts what comes next.
let state = { items: [], total: 0, hasMore: false, status: "idle", requests: 0 };
const listeners = new Set();
let loading = null;

function setState(patch) {
  state = { ...state, ...patch };
  listeners.forEach((listener) => listener());
}

function fetchBatch(before) {
  const params = before ? { before, size: PAGE_SIZE } : { page: 0, size: PAGE_SIZE };
  return api.get("/user/notifications", { params }).then(({ data }) => ({
    items: data?.content || [],
    remaining: data?.page?.totalElements ?? 0,
  }));
}

function loadRequests() {
  return api.get("/posts/pending-features/count")
    .then(({ data }) => setState({ requests: Number(data?.count) || 0 }))
    .catch((err) => console.error("Error loading feature requests:", err));
}

/** Call after answering a feature request, in case live updates are down */
export const refreshRequests = loadRequests;

// Reload the newest page, keeping the list the same length if it can
function reloadFirst() {
  return fetchBatch(null)
    .then(({ items, remaining }) => setState({ items, total: remaining, hasMore: items.length < remaining, status: "ready" }))
    .catch((err) => console.error("Error reloading notifications:", err));
}

function onLiveEvent(event) {
  if (event?.type === "NOTIFICATION" && event.notification) {
    const n = event.notification;
    if (state.items.some((x) => x.notificationId === n.notificationId)) return;
    setState({ items: [n, ...state.items], total: state.total + 1 });
  } else if (event?.type === "NOTIFICATIONS_CHANGED") {
    reloadFirst();
  } else if (event?.type === "REQUESTS") {
    setState({ requests: Number(event.count) || 0 });
  }
}

let connectedBefore = false;
function onLiveConnect() {
  // The first connect comes right after the first load; later ones are
  // reconnects, which may have missed something
  if (connectedBefore) {
    reloadFirst();
    loadRequests();
  }
  connectedBefore = true;
}

function loadFirst(userName) {
  startLiveUpdates(userName, { onEvent: onLiveEvent, onConnect: onLiveConnect });
  if (loading || state.status === "ready") return loading;
  setState({ status: "loading" });
  loadRequests();
  loading = fetchBatch(null)
    .then(({ items, remaining }) => setState({ items, total: remaining, hasMore: items.length < remaining, status: "ready" }))
    .catch((err) => {
      console.error("Error loading notifications:", err);
      setState({ status: "error" });
    })
    .finally(() => { loading = null; });
  return loading;
}

function loadMore() {
  if (loading || !state.hasMore || state.items.length === 0) return loading;
  setState({ status: "loadingMore" });
  const last = state.items[state.items.length - 1];
  loading = fetchBatch(last.time)
    .then(({ items, remaining }) => {
      const seen = new Set(state.items.map((n) => n.notificationId));
      const merged = [...state.items, ...items.filter((n) => !seen.has(n.notificationId))];
      setState({
        items: merged,
        total: merged.length + Math.max(0, remaining - items.length),
        hasMore: remaining > items.length,
        status: "ready",
      });
    })
    .catch((err) => {
      console.error("Error loading more notifications:", err);
      setState({ status: "ready" });
    })
    .finally(() => { loading = null; });
  return loading;
}

async function remove(notificationId) {
  if (!notificationId) return;
  const before = state;
  // Optimistic: gone immediately, restored if the server says no
  setState({ items: state.items.filter((n) => n.notificationId !== notificationId), total: Math.max(0, state.total - 1) });
  try {
    await api.delete(`/user/notifications/${encodeURIComponent(notificationId)}`);
  } catch (err) {
    console.error("Error deleting notification:", err);
    if (err.response?.status !== 404) setState({ items: before.items, total: before.total });
  }
}

async function clearAll() {
  const before = state;
  setState({ items: [], total: 0, hasMore: false });
  try {
    await api.post("/user/notifications/clear");
  } catch (err) {
    console.error("Error clearing notifications:", err);
    setState({ items: before.items, total: before.total, hasMore: before.hasMore });
  }
}

function subscribe(listener) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

const getSnapshot = () => state;

/**
 * Your notifications: { items, total, hasMore, status, requests, loadMore, remove, clearAll }.
 * requests is how many feature requests are waiting for you.
 * Pass your user name once you're known; null (e.g. logged out) skips loading.
 */
export default function useNotifications(userName) {
  const snapshot = useSyncExternalStore(subscribe, getSnapshot);
  useEffect(() => {
    if (userName) loadFirst(userName);
  }, [userName]);
  return {
    ...snapshot,
    loadMore,
    remove,
    clearAll,
  };
}
