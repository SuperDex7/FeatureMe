// Conversations: REST for history and files, the shared socket for live messages.
import api from './api';
import { joinSocket, socket } from './live';

const pageOf = (data) => ({
  items: data?.content || [],
  totalPages: data?.page?.totalPages ?? 0,
});

export const getChats = (page = 0, size = 30) =>
  api.get('/chats/get/chats', { params: { page, size } }).then((r) => pageOf(r.data));

/** Oldest first within the page; page 0 is the newest messages */
export const getMessages = (chatRoomId, page = 0, size = 20) =>
  api.get(`/chats/${encodeURIComponent(chatRoomId)}/messages/paged`, { params: { page, size } }).then((r) => r.data || []);

export const createChat = (users, chatName = '') =>
  api.post('/chats/create', { users, chatname: chatName }).then((r) => {
    if (r.data) rememberChats([r.data]);
    return r.data;
  });

export const deleteChat = (chatRoomId) => api.delete(`/chats/${encodeURIComponent(chatRoomId)}`);

export const addPerson = (chatRoomId, userName) =>
  api.post(`/chats/${encodeURIComponent(chatRoomId)}/users`, null, { params: { username: userName } }).then((r) => r.data);

export const removePerson = (chatRoomId, userName) =>
  api.delete(`/chats/${encodeURIComponent(chatRoomId)}/users/${encodeURIComponent(userName)}`).then((r) => r.data);

/** file: { uri, name, mimeType } from a picker */
export function sendFile(chatRoomId, file, onProgress) {
  const form = new FormData();
  form.append('file', { uri: file.uri, name: file.name || `file-${Date.now()}`, type: file.mimeType || 'application/octet-stream' });
  return api.post(`/chats/${encodeURIComponent(chatRoomId)}/files`, form, {
    timeout: 0,
    onUploadProgress: (e) => { if (e.total && onProgress) onProgress(e.loaded / e.total); },
  }).then((r) => r.data);
}

/**
 * Follow one chat live. onMessage gets each new message; onReconnect runs after the
 * socket comes back, so the screen can reload anything it missed. Returns a stop function.
 */
export function followChat(chatRoomId, { onMessage, onReconnect }) {
  let sub = null;
  let first = true;
  const release = joinSocket((client) => {
    try { sub?.unsubscribe(); } catch { /* old socket */ }
    sub = client.subscribe(`/topic/chat/${chatRoomId}`, (frame) => {
      try {
        onMessage(JSON.parse(frame.body));
      } catch {
        // Ignore a malformed message
      }
    });
    if (!first) onReconnect?.();
    first = false;
  });
  return () => {
    release();
    try { sub?.unsubscribe(); } catch { /* socket already closed */ }
  };
}

/** Returns false when not connected (the caller should say so) */
export function sendMessage(chatRoomId, text, sender) {
  const client = socket();
  if (!client) return false;
  client.publish({
    destination: `/app/chat/${chatRoomId}/send`,
    body: JSON.stringify({ message: text, sender, chatRoomId, type: 'CHAT' }),
  });
  return true;
}

export function announceLeave(chatRoomId, sender) {
  const client = socket();
  if (!client) return;
  client.publish({
    destination: `/app/chat/${chatRoomId}/leave`,
    body: JSON.stringify({ sender, chatRoomId, type: 'LEAVE' }),
  });
}

/** Title for a chat: its name, or the other people's names */
export function chatTitle(chat, me) {
  const others = (chat?.users || []).filter((u) => u !== me);
  if (others.length === 1) return others[0];
  const name = chat?.chatName || chat?.chatname;
  // A name that's just the members' names (the default) reads better without your own
  const isDefault = name && name.split(',').map((x) => x.trim()).sort().join() === [...(chat?.users || [])].sort().join();
  if (name && name.trim() && !isDefault) return name.trim();
  if (others.length === 0) return 'Just you';
  return others.join(', ');
}

// The chat list and a chat use different id field names
export const chatIdOf = (chat) => chat?.ChatId || chat?.chatRoomId || chat?.chatId;

const SYSTEM_TYPES = ['JOIN', 'LEAVE', 'CREATE'];

/** Files and chat photo changes arrive as text with "| FILE_URL:" style markers (same as the website) */
export function parseMessage(message) {
  const text = message?.message || '';
  if (text.includes('| PHOTO_URL:')) {
    const url = text.match(/\| PHOTO_URL:([^|]+)/)?.[1]?.trim() || null;
    return { kind: 'system', text: text.split('|')[0].trim(), photo: url };
  }
  if (message?.type === 'FILE' || text.includes('| FILE_URL:')) {
    // Only https links (files are uploaded to our storage)
    const found = text.match(/\| FILE_URL:([^|]+)/)?.[1]?.trim() || null;
    const url = found && /^https:\/\//i.test(found) ? found : null;
    const size = Number(text.match(/\| FILE_SIZE:(\d+)/)?.[1] || 0);
    const name = text.match(/sent a file: ([^|]+)/)?.[1]?.trim() || 'File';
    const target = url || name;
    let fileKind = 'other';
    if (/\.(jpe?g|png|gif|webp|heic)(\?|$)/i.test(target)) fileKind = 'image';
    else if (/\.(mp3|wav|ogg|m4a)(\?|$)/i.test(target)) fileKind = 'audio';
    else if (/\.(mp4|mov|webm)(\?|$)/i.test(target)) fileKind = 'video';
    return { kind: 'file', fileKind, url, size, name };
  }
  if (SYSTEM_TYPES.includes(message?.type)) return { kind: 'system', text };
  return { kind: 'text', text };
}

export function previewText(text) {
  if (!text) return 'No messages yet';
  return text.split(/\s*\|\s*(?:PHOTO_URL|FILE_URL):/)[0];
}

// Chats seen in the list, so a chat screen can show its name and people straight away
const known = new Map();
export function rememberChats(list) {
  list.forEach((c) => known.set(chatIdOf(c), c));
}
export const knownChat = (id) => known.get(id) || null;

/** Finds a chat by id (from the list cache, else by loading the list) */
export async function findChat(id) {
  if (known.has(id)) return known.get(id);
  const { items } = await getChats(0, 100);
  rememberChats(items);
  return known.get(id) || null;
}

/** Opens your one-to-one chat with someone, starting one if there isn't one. Returns its id. */
export async function directChatWith(me, them) {
  const { items } = await getChats(0, 100);
  rememberChats(items);
  const existing = items.find((c) => {
    const users = c.users || [];
    return users.length === 2 && users.includes(me) && users.includes(them);
  });
  if (existing) return chatIdOf(existing);
  const chat = await createChat([them], `${me}, ${them}`);
  return chatIdOf(chat);
}
