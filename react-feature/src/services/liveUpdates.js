import { wsURL } from "../config/api";

// One WebSocket per page for your own live updates (new notifications,
// feature request count). Reconnects on its own after a drop, and calls
// onConnect each time so the page can catch up on anything it missed.
// Messages has its own socket for chats (services/ChatService.js).

let client = null;
let current = null; // { userName, onEvent, onConnect }
let retryDelay = 2000;
let retryTimer = null;
let connecting = false;

function scheduleRetry() {
  if (!current || retryTimer) return;
  retryTimer = setTimeout(() => {
    retryTimer = null;
    open();
  }, retryDelay);
  retryDelay = Math.min(retryDelay * 2, 60000);
}

async function open() {
  if (!current || connecting || client) return;
  connecting = true;
  const { userName } = current;
  try {
    const [{ default: SockJS }, { default: Stomp }] = await Promise.all([import("sockjs-client"), import("stompjs")]);
    if (!current || current.userName !== userName) return;
    const stomp = Stomp.over(new SockJS(wsURL));
    stomp.debug = null;
    client = stomp;
    stomp.connect({}, () => {
      retryDelay = 2000;
      stomp.subscribe(`/topic/live/${userName}`, (frame) => {
        try {
          current?.onEvent(JSON.parse(frame.body));
        } catch (err) {
          console.error("Bad live update:", err);
        }
      });
      current?.onConnect();
    }, () => {
      // Closed or refused: try again later
      if (client === stomp) client = null;
      scheduleRetry();
    });
  } catch (err) {
    console.error("Live updates unavailable:", err);
    client = null;
    scheduleRetry();
  } finally {
    connecting = false;
  }
}

// Back on the tab after the computer slept: reconnect now instead of waiting
if (typeof document !== "undefined") {
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && current && !client && !connecting) {
      clearTimeout(retryTimer);
      retryTimer = null;
      open();
    }
  });
}

/** Starts live updates for this user (does nothing if already started for them) */
export function startLiveUpdates(userName, { onEvent, onConnect }) {
  if (!userName) return;
  if (current?.userName === userName) {
    current = { userName, onEvent, onConnect };
    return;
  }
  stopLiveUpdates();
  current = { userName, onEvent, onConnect };
  open();
}

export function stopLiveUpdates() {
  current = null;
  clearTimeout(retryTimer);
  retryTimer = null;
  if (client) {
    try { client.disconnect(() => {}); } catch { /* already closed */ }
    client = null;
  }
}
