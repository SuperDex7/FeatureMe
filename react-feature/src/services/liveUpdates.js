import { wsURL } from "../config/api";

// The page's one WebSocket. It carries your own live updates (new
// notifications, feature request count) and, on Messages, your chats
// (services/ChatService.js borrows it with getSocket). Reconnects on its own
// after a drop; onConnect listeners run on every (re)connect so subscriptions
// can be set up again and the page can catch up on anything it missed.

let client = null; // connected STOMP client, or null
let connecting = null; // promise while connecting
let live = null; // { userName, onEvent, onConnect }
let liveSub = null;
let users = 0; // chat pages borrowing the socket
const connectListeners = new Set();
let retryDelay = 2000;
let retryTimer = null;

const wanted = () => Boolean(live) || users > 0;

function scheduleRetry() {
  if (!wanted() || retryTimer) return;
  retryTimer = setTimeout(() => {
    retryTimer = null;
    open().catch(() => {});
  }, retryDelay);
  retryDelay = Math.min(retryDelay * 2, 60000);
}

function subscribeLive() {
  if (!client || !live || liveSub) return;
  liveSub = client.subscribe(`/topic/live/${live.userName}`, (frame) => {
    try {
      live?.onEvent(JSON.parse(frame.body));
    } catch (err) {
      console.error("Bad live update:", err);
    }
  });
}

function open() {
  if (client) return Promise.resolve(client);
  if (connecting) return connecting;
  connecting = Promise.all([import("sockjs-client"), import("stompjs")])
    .then(([{ default: SockJS }, { default: Stomp }]) => new Promise((resolve, reject) => {
      const stomp = Stomp.over(new SockJS(wsURL));
      stomp.debug = null;
      let up = false;
      stomp.connect({}, () => {
        up = true;
        client = stomp;
        connecting = null;
        retryDelay = 2000;
        subscribeLive();
        live?.onConnect();
        connectListeners.forEach((listener) => listener(stomp));
        resolve(stomp);
      }, (error) => {
        // Refused, or closed later: forget it and try again if still needed
        if (client === stomp) client = null;
        liveSub = null;
        if (!up) {
          connecting = null;
          reject(error);
        }
        scheduleRetry();
      });
    }))
    .catch((err) => {
      connecting = null;
      scheduleRetry();
      throw err;
    });
  return connecting;
}

// Back on the tab after the computer slept: reconnect now instead of waiting
if (typeof document !== "undefined") {
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && wanted() && !client && !connecting) {
      clearTimeout(retryTimer);
      retryTimer = null;
      open().catch(() => {});
    }
  });
}

/** Starts live updates for this user (does nothing new if already started for them) */
export function startLiveUpdates(userName, { onEvent, onConnect }) {
  if (!userName) return;
  if (live?.userName === userName) {
    live = { userName, onEvent, onConnect };
    return;
  }
  if (liveSub) {
    try { liveSub.unsubscribe(); } catch { /* socket already gone */ }
    liveSub = null;
  }
  live = { userName, onEvent, onConnect };
  if (client) subscribeLive();
  else open().catch(() => {});
}

/**
 * For chats: the connected socket (connecting if needed). onConnect runs on
 * every later reconnect, to subscribe again. Call the returned release() when done.
 */
export async function getSocket(onConnect) {
  users += 1;
  connectListeners.add(onConnect);
  const release = () => {
    if (!connectListeners.delete(onConnect)) return;
    users -= 1;
  };
  try {
    return { client: await open(), release };
  } catch (err) {
    release();
    throw err;
  }
}

export const isSocketConnected = () => client !== null;
/** The connected client right now, or null */
export const currentSocket = () => client;
