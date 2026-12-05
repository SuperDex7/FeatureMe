import api from "./AuthService";

/** type: POST, COMMENT, PROFILE (targetId = user name) or MESSAGE */
export const reportContent = (type, targetId, reason, details) =>
  api.post("/reports", { type, targetId, reason, details }).then((r) => r.data);
