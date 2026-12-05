// Your notifications and waiting feature requests, kept live over the shared socket.
// Same behaviour as the website's useNotifications hook.
import { useSyncExternalStore } from 'react';
import api from './api';
import { onConnectionChange, startLive, stopLive } from './live';
import { onAuthChange, refreshMe } from './session';

const PAGE_SIZE = 20;
const empty = { items: [], total: 0, hasMore: false, status: 'idle', requests: 0 };
let state = empty;
const listeners = new Set();
let loading = null;
let connectedBefore = false;

function setState(patch) {
  state = { ...state, ...patch };
  listeners.forEach((l) => l());
}

function fetchBatch(before) {
  const params = before ? { before, size: PAGE_SIZE } : { page: 0, size: PAGE_SIZE };
  return api.get('/user/notifications', { params }).then(({ data }) => ({
    items: data?.content || [],
    remaining: data?.page?.totalElements ?? 0,
  }));
}

export function refreshRequests() {
  return api.get('/posts/pending-features/count')
    .then(({ data }) => setState({ requests: Number(data?.count) || 0 }))
    .catch(() => {});
}

export function reloadNotifications() {
  return fetchBatch(null)
    .then(({ items, remaining }) => setState({ items, total: remaining, hasMore: items.length < remaining, status: 'ready' }))
    .catch(() => setState({ status: state.status === 'loading' ? 'error' : state.status }));
}

function onEvent(event) {
  if (event?.type === 'NOTIFICATION' && event.notification) {
    const n = event.notification;
    if (state.items.some((x) => x.notificationId === n.notificationId)) return;
    setState({ items: [n, ...state.items], total: state.total + 1 });
  } else if (event?.type === 'NOTIFICATIONS_CHANGED') {
    reloadNotifications();
  } else if (event?.type === 'REQUESTS') {
    setState({ requests: Number(event.count) || 0 });
  }
}

function start(userName) {
  startLive(userName, onEvent);
  connectedBefore = false;
  setState({ status: 'loading' });
  refreshRequests();
  loading = reloadNotifications().finally(() => { loading = null; });
}

export function loadMoreNotifications() {
  if (loading || !state.hasMore || state.items.length === 0) return loading;
  setState({ status: 'loadingMore' });
  const last = state.items[state.items.length - 1];
  loading = fetchBatch(last.time)
    .then(({ items, remaining }) => {
      const seen = new Set(state.items.map((n) => n.notificationId));
      const merged = [...state.items, ...items.filter((n) => !seen.has(n.notificationId))];
      setState({
        items: merged,
        total: merged.length + Math.max(0, remaining - items.length),
        hasMore: remaining > items.length,
        status: 'ready',
      });
    })
    .catch(() => setState({ status: 'ready' }))
    .finally(() => { loading = null; });
  return loading;
}

export async function removeNotification(notificationId) {
  if (!notificationId) return;
  const before = state;
  setState({ items: state.items.filter((n) => n.notificationId !== notificationId), total: Math.max(0, state.total - 1) });
  try {
    await api.delete(`/user/notifications/${encodeURIComponent(notificationId)}`);
  } catch (err) {
    if (err.response?.status !== 404) setState({ items: before.items, total: before.total });
  }
}

export async function clearNotifications() {
  const before = state;
  setState({ items: [], total: 0, hasMore: false });
  try {
    await api.post('/user/notifications/clear');
  } catch {
    setState({ items: before.items, total: before.total, hasMore: before.hasMore });
  }
}

/** After the socket reconnects, catch up on anything missed while it was down */
onConnectionChange((up) => {
  if (!up || state.status === 'idle') return;
  if (connectedBefore) {
    reloadNotifications();
    refreshRequests();
    refreshMe().catch(() => {});
  }
  connectedBefore = true;
});

onAuthChange((session) => {
  if (session.status === 'in') {
    if (session.user?.userName) start(session.user.userName);
  } else {
    stopLive();
    state = empty;
    listeners.forEach((l) => l());
  }
});

const subscribe = (l) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
const getSnapshot = () => state;

/** { items, total, hasMore, status, requests } */
export function useNotifications() {
  return useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
}
