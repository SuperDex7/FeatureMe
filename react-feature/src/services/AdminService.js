import api from "./AuthService";

// The admin page. The server answers "not found" to anyone who isn't an admin.

export const getReports = (status = "open", page = 0) =>
  api.get("/admin/reports", { params: { status, page } }).then((r) => r.data);
export const closeReport = (id, outcome, note) =>
  api.post(`/admin/reports/${id}/close`, { outcome, note }).then((r) => r.data);
export const getMoney = () => api.get("/admin/money").then((r) => r.data);
