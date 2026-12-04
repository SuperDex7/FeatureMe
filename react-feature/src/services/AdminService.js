import api from "./AuthService";

// The admin page. The server answers "not found" to anyone who isn't an admin.

export const getReports = (status = "open", page = 0) =>
  api.get("/admin/reports", { params: { status, page } }).then((r) => r.data);
export const closeReport = (id, outcome, note) =>
  api.post(`/admin/reports/${id}/close`, { outcome, note }).then((r) => r.data);
export const getMoney = () => api.get("/admin/money").then((r) => r.data);

// Moderation
export const searchUsers = (q) => api.get("/admin/users", { params: { q } }).then((r) => r.data);
export const getUser = (id) => api.get(`/admin/users/${id}`).then((r) => r.data);
export const timeOutUser = (id, length, reason) =>
  api.post(`/admin/users/${id}/timeout`, { length, reason }).then((r) => r.data);
export const endTimeout = (id) => api.post(`/admin/users/${id}/timeout/end`).then((r) => r.data);
export const banUser = (id, reason) => api.post(`/admin/users/${id}/ban`, { reason }).then((r) => r.data);
export const unbanUser = (id) => api.post(`/admin/users/${id}/unban`).then((r) => r.data);
export const findPost = (ref) => api.get("/admin/post", { params: { ref } }).then((r) => r.data);
export const holdPost = (id, reason) => api.post(`/admin/posts/${id}/hold`, { reason }).then((r) => r.data);
export const releasePost = (id) => api.post(`/admin/posts/${id}/release`).then((r) => r.data);
export const deletePost = (id, reason) => api.post(`/admin/posts/${id}/delete`, { reason }).then((r) => r.data);
export const getActions = () => api.get("/admin/actions").then((r) => r.data);
export const getNumbers = () => api.get("/admin/numbers").then((r) => r.data);

// Content
export const adminDeleteComment = (id, reason) => api.post(`/admin/comments/${id}/delete`, { reason }).then((r) => r.data);
/** which: profilePic or banner */
export const removeImage = (userId, which, reason) =>
  api.post(`/admin/users/${userId}/remove-image`, { which, reason }).then((r) => r.data);
export const getContentReports = (status = "open", page = 0) =>
  api.get("/admin/content-reports", { params: { status, page } }).then((r) => r.data);
export const closeContentReport = (id, outcome, note) =>
  api.post(`/admin/content-reports/${id}/close`, { outcome, note }).then((r) => r.data);

// "Report a bug" reports
export const getBugReports = (status = "open", page = 0) =>
  api.get("/admin/bug-reports", { params: { status, page } }).then((r) => r.data);
export const closeBugReport = (id, outcome, note) =>
  api.post(`/admin/bug-reports/${id}/close`, { outcome, note }).then((r) => r.data);
export const recordContentReportAction = (id, key, did) =>
  api.post(`/admin/content-reports/${id}/actions`, { key, did }).then((r) => r.data);
// Launch: people who reserved a name before FeatureMe opened, and the "We're live" email
export const getLaunchEmails = () => api.get("/launch/emails").then((r) => r.data);
export const sendLaunchEmails = () => api.post("/launch/emails").then((r) => r.data);
