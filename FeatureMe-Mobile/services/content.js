// Posts, people, follows, likes, comments, feature requests and reports.
import { useSyncExternalStore } from 'react';
import api, { saveToken } from './api';
import { currentUser, useSession } from './session';

const pageOf = (data) => ({
  items: data?.content || [],
  page: data?.page?.number ?? 0,
  totalPages: data?.page?.totalPages ?? 0,
  total: data?.page?.totalElements ?? 0,
});

// ---- Posts -----------------------------------------------------------------

/** sort: 'time' (newest) | 'likes' (most liked) */
export function getFeed({ page = 0, size = 10, sort = 'time' } = {}) {
  const url = sort === 'likes' ? '/posts/get/likesdesc' : '/posts/get';
  return api.get(url, { params: { page, size } }).then((r) => pageOf(r.data));
}

export function searchPosts({ search = '', genres = [], sort = 'time', page = 0, size = 10 }) {
  return api.get('/posts/get/advanced-search', {
    params: { page, size, search: search.trim(), genres: genres.join(','), sortBy: sort },
  }).then((r) => pageOf(r.data));
}

export const getPost = (id) => api.get(`/posts/get/id/${encodeURIComponent(id)}`).then((r) => r.data);
export const getPostsByUser = (userName, page = 0, size = 12) =>
  api.get(`/posts/get/by-user/${encodeURIComponent(userName)}`, { params: { page, size } }).then((r) => pageOf(r.data));
export const getPostsFeaturing = (userName, page = 0, size = 12) =>
  api.get(`/posts/get/featuring/${encodeURIComponent(userName)}`, { params: { page, size } }).then((r) => pageOf(r.data));
export const getLikedPosts = (page = 0, size = 12) =>
  api.get('/posts/liked', { params: { page, size } }).then((r) => pageOf(r.data));
export const getTrending = (page = 0, size = 10) =>
  api.get('/posts/get/likesdesc', { params: { page, size } }).then((r) => pageOf(r.data));

export const deletePost = (id) => api.delete(`/posts/delete/${encodeURIComponent(id)}`);

export function addView(id) {
  const me = currentUser();
  return api.post(`/posts/view/${encodeURIComponent(id)}`, null, { params: me ? { userName: me.userName } : {} }).catch(() => {});
}

export function trackDownload(id) {
  const me = currentUser();
  return api.post(`/posts/download/${encodeURIComponent(id)}`, null, { params: me ? { userName: me.userName } : {} }).catch(() => {});
}

// ---- Likes -----------------------------------------------------------------
// The feed only carries the 10 newest likes, so likes toggled in this session are remembered here.

const likeOverrides = new Map(); // postId -> { liked, total } (always a new object when it changes)
const likeListeners = new Set();
const notifyLikes = () => likeListeners.forEach((l) => l());
const subscribeLikes = (l) => {
  likeListeners.add(l);
  return () => likeListeners.delete(l);
};

export function useLikeState(post) {
  // The override comes through useSyncExternalStore itself, so React (and the React
  // Compiler, which caches what it can) sees it change and redraws right away
  const postId = post?.id;
  const override = useSyncExternalStore(
    subscribeLikes,
    () => (postId ? likeOverrides.get(postId) : undefined),
    () => (postId ? likeOverrides.get(postId) : undefined),
  );
  const me = useSession().user?.userName;
  if (override) return override;
  const liked = Boolean(me && post?.likes?.some((l) => l.userName === me));
  return { liked, total: post?.totalLikes ?? post?.likes?.length ?? 0 };
}

/** Ask the server whether I like this post (the feed's list is only the newest 10) */
export async function checkLiked(post) {
  const me = currentUser()?.userName;
  if (!me || !post) return;
  try {
    const { data } = await api.get(`/posts/likes/${encodeURIComponent(post.id)}/check/${encodeURIComponent(me)}`);
    const current = likeOverrides.get(post.id);
    likeOverrides.set(post.id, { liked: Boolean(data), total: current?.total ?? post.totalLikes ?? 0 });
    notifyLikes();
  } catch {
    // Keep the guess from the feed
  }
}

export async function toggleLike(post, current) {
  const next = { liked: !current.liked, total: Math.max(0, current.total + (current.liked ? -1 : 1)) };
  likeOverrides.set(post.id, next);
  notifyLikes();
  try {
    await api.post(`/posts/add/like/${encodeURIComponent(post.id)}`);
  } catch (err) {
    likeOverrides.set(post.id, current);
    notifyLikes();
    throw err;
  }
}

// ---- Comments --------------------------------------------------------------

export const getComments = (postId, page = 0, size = 20) =>
  api.get(`/posts/comments/${encodeURIComponent(postId)}/paginated`, { params: { page, size } }).then((r) => pageOf(r.data));
export const addComment = (postId, text) =>
  api.post(`/posts/add/comment/${encodeURIComponent(postId)}`, text, { headers: { 'Content-Type': 'text/plain' } });
export const deleteComment = (commentId) => api.delete(`/posts/delete/comment/${encodeURIComponent(commentId)}`);

// ---- Feature requests ------------------------------------------------------

export const getPendingFeatures = () => api.get('/posts/pending-features').then((r) => r.data || []);
export const approveFeature = (postId) => api.post(`/posts/approve-feature/${encodeURIComponent(postId)}`);
export const rejectFeature = (postId) => api.post(`/posts/reject-feature/${encodeURIComponent(postId)}`);

// ---- People ----------------------------------------------------------------

export const getUser = (userName) => api.get(`/user/get/${encodeURIComponent(userName)}`).then((r) => r.data);
export const searchPeople = (q, page = 0, size = 20) =>
  api.get(`/user/get/search/${encodeURIComponent(q.trim())}`, { params: { page, size } }).then((r) => pageOf(r.data));
export const getRelationship = (userName) =>
  api.get(`/user-relations/${encodeURIComponent(userName)}/summary`).then((r) => r.data);
export const toggleFollow = (userName) => api.post(`/user-relations/follow/${encodeURIComponent(userName)}`);
export const getFollowers = (userName, page = 0, size = 20) =>
  api.get(`/user-relations/${encodeURIComponent(userName)}/followers`, { params: { page, size } }).then((r) => pageOf(r.data));
export const getFollowing = (userName, page = 0, size = 20) =>
  api.get(`/user-relations/${encodeURIComponent(userName)}/following`, { params: { page, size } }).then((r) => pageOf(r.data));
export const getSuggestions = (limit = 10) =>
  api.get('/user-relations/suggestions', { params: { limit } }).then((r) => r.data || []);

export const updateProfile = (formData) => api.patch('/user/update', formData);
// Changing it logs out every other device; the server sends this one a fresh login to keep
export async function changePassword(currentPassword, newPassword) {
  const res = await api.post('/user/change-password', { currentPassword, newPassword });
  if (res.data?.token) await saveToken(res.data.token);
  return res;
}
export const deleteAccount = (userId) => api.delete(`/user/delete/${encodeURIComponent(userId)}`);

// ---- Reports ---------------------------------------------------------------
// Same reasons as the website (react-feature/src/constants/reportReasons.js); the server checks them.

export const REPORT_REASONS = {
  POST: [
    { value: 'SPAM', label: 'Spam or a scam' },
    { value: 'STOLEN_MUSIC', label: 'Stolen music, or not theirs to share' },
    { value: 'SEXUAL', label: 'Sexual content' },
    { value: 'HATE', label: 'Hate or harassment' },
    { value: 'VIOLENCE', label: 'Violence or something dangerous' },
    { value: 'OTHER', label: 'Something else' },
  ],
  COMMENT: [
    { value: 'SPAM', label: 'Spam or a scam' },
    { value: 'HARASSMENT', label: 'Harassment or bullying' },
    { value: 'HATE', label: 'Hate speech' },
    { value: 'SEXUAL', label: 'Sexual content' },
    { value: 'OTHER', label: 'Something else' },
  ],
  PROFILE: [
    { value: 'IMPERSONATION', label: 'Pretending to be someone else' },
    { value: 'INAPPROPRIATE_IMAGE', label: 'Inappropriate picture or banner' },
    { value: 'SPAM', label: 'Spam or a scam' },
    { value: 'HATE', label: 'Hate or harassment' },
    { value: 'OTHER', label: 'Something else' },
  ],
  MESSAGE: [
    { value: 'SPAM', label: 'Spam or a scam' },
    { value: 'HARASSMENT', label: 'Harassment or bullying' },
    { value: 'SEXUAL', label: 'Unwanted sexual content' },
    { value: 'THREATS', label: 'Threats' },
    { value: 'OTHER', label: 'Something else' },
  ],
};

export const sendReport = (type, targetId, reason, details) =>
  api.post('/reports', { type, targetId, reason, details: details?.trim() || '' });

// ---- Licences (shown in the buy section; buying happens on the website) ----

export const getListing = (postId) => api.get(`/purchases/quote/${encodeURIComponent(postId)}`).then((r) => r.data);

export const formatCents = (cents) => `$${(Number(cents || 0) / 100).toFixed(2).replace(/\.00$/, '')}`;

// ---- Demos (short clips on a profile; Free up to 3, Plus up to 6) ---------

export const getDemos = (userId) => api.get(`/demos/get/user/${encodeURIComponent(userId)}`).then((r) => r.data || []);
export const deleteDemo = (demoId) => api.delete(`/demos/delete/${encodeURIComponent(demoId)}`);

/** file: { uri, name, mimeType } from the document picker */
export function createDemo(title, file) {
  const form = new FormData();
  form.append('demo', JSON.stringify({ title: title.trim(), features: [] }));
  form.append('file', { uri: file.uri, name: file.name || `demo-${Date.now()}.mp3`, type: file.mimeType || 'audio/mpeg' });
  return api.post('/demos/create', form, { timeout: 0 }).then((r) => r.data);
}

/** A demo, shaped like a post so the player can play it */
export const demoTrack = (demo, userName) => ({
  id: `demo-${demo.id}`,
  title: demo.title,
  music: demo.songUrl,
  author: { userName },
  noView: true,
});
