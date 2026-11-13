import api from "./AuthService";

// Buying and selling posts. Prices are in cents on the wire.

export const formatCents = (cents) =>
  new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" }).format((cents || 0) / 100);

/** The server's message for a failed request, if it sent one */
export const saleError = (err, fallback) =>
  err?.response?.data?.error || (err?.response ? fallback : "Couldn't reach the server. Check your connection and try again.");

// Creators
export const getSellerStatus = () => api.get("/purchases/seller").then((r) => r.data);
export const startPayoutSetup = () => api.post("/purchases/seller/onboard").then((r) => r.data.url);
export const getPayoutDashboard = () => api.post("/purchases/seller/dashboard").then((r) => r.data.url);
export const updateListing = (postId, price, downloadFile) => {
  const form = new FormData();
  if (downloadFile) form.append("download", downloadFile);
  return api.put(`/purchases/posts/${postId}/listing`, form, {
    params: { price },
    headers: { "Content-Type": "multipart/form-data" },
    timeout: 0,
  }).then((r) => r.data);
};

// Buyers
export const getQuote = (postId) => api.get(`/purchases/quote/${postId}`).then((r) => r.data);
export const startCheckout = (postId) => api.post(`/purchases/checkout/${postId}`).then((r) => r.data.url);
export const getOwned = (postIds) =>
  postIds.length ? api.get("/purchases/owned", { params: { ids: postIds.join(",") } }).then((r) => r.data) : Promise.resolve([]);
export const getMyPurchases = (page = 0, size = 20) =>
  api.get("/purchases/mine", { params: { page, size } }).then((r) => r.data);
export const getDownloadLink = (postId) => api.get(`/purchases/download/${postId}`).then((r) => r.data);

/** Starts the paid file download in the browser (the link works for 5 minutes) */
export async function downloadPurchase(postId) {
  const { url } = await getDownloadLink(postId);
  const link = document.createElement("a");
  link.href = url;
  link.rel = "noopener";
  document.body.appendChild(link);
  link.click();
  link.remove();
}
