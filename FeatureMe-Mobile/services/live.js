// One STOMP connection for the whole app: live notifications, request counts and chats.
// The mobile app sends its login as a Bearer header on CONNECT (the website uses a cookie).
import { AppState } from 'react-native';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { SOCKET_URL, getToken } from './api';

let client = null; // Client instance while wanted
let connected = false;
let userName = null; // whose live topic to follow
let onLiveEvent = null;
let liveSub = null;
const connectListeners = new Set(); // run on every (re)connect
const statusListeners = new Set();

function setConnected(value) {
  connected = value;
  statusListeners.forEach((l) => l(value));
}

function subscribeLive() {
  if (!client || !connected || !userName || liveSub) return;
  liveSub = client.subscribe(`/topic/live/${userName}`, (frame) => {
    try {
      onLiveEvent?.(JSON.parse(frame.body));
    } catch {
      // Ignore a malformed event
    }
  });
}

function ensureClient() {
  if (client) return client;
  client = new Client({
    webSocketFactory: () => new SockJS(SOCKET_URL),
    beforeConnect: async () => {
      const token = await getToken();
      if (client) client.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
    },
    reconnectDelay: 4000,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000,
    appendMissingNULLonIncoming: true, // React Native drops the NULL that ends STOMP frames
    debug: () => {},
    onConnect: () => {
      liveSub = null;
      setConnected(true);
      subscribeLive();
      connectListeners.forEach((l) => {
        try { l(client); } catch { /* a screen's resubscribe failed; others still run */ }
      });
    },
    onWebSocketClose: () => {
      liveSub = null;
      setConnected(false);
    },
    onStompError: () => setConnected(false),
  });
  client.activate();
  return client;
}

/** Start following this person's live topic. Call stopLive() on logout. */
export function startLive(name, onEvent) {
  onLiveEvent = onEvent;
  if (userName !== name && liveSub) {
    try { liveSub.unsubscribe(); } catch { /* already gone */ }
    liveSub = null;
  }
  userName = name;
  ensureClient();
  subscribeLive();
}

export function stopLive() {
  userName = null;
  onLiveEvent = null;
  liveSub = null;
  connectListeners.clear();
  const c = client;
  client = null;
  setConnected(false);
  if (c) c.deactivate().catch(() => {});
}

/**
 * For chat screens: onConnect(client) runs now if connected and after every reconnect,
 * so the screen can (re)subscribe. Returns a release function.
 */
export function joinSocket(onConnect) {
  connectListeners.add(onConnect);
  ensureClient();
  if (connected) onConnect(client);
  return () => connectListeners.delete(onConnect);
}

export const isConnected = () => connected;
export const socket = () => (connected ? client : null);

export function onConnectionChange(listener) {
  statusListeners.add(listener);
  return () => statusListeners.delete(listener);
}

// Phones suspend sockets in the background: reconnect straight away on return
AppState.addEventListener('change', (next) => {
  if (next === 'active' && client && !connected) {
    client.deactivate().then(() => client?.activate()).catch(() => {});
  }
});
