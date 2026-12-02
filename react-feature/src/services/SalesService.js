import api from "./AuthService";
import { SELLER_TERMS_VERSION } from "../constants/saleTerms";

// Buying and selling posts. Prices are in cents on the wire.

export const formatCents = (cents) =>
  new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" }).format((cents || 0) / 100);

/** The server's message for a failed request, if it sent one */
export const saleError = (err, fallback) =>
  err?.response?.data?.error || (err?.response ? fallback : "Couldn't reach the server. Check your connection and try again.");

// Creators
export const getSellerStatus = () => api.get("/purchases/seller").then((r) => r.data);
/** Agreeing to the seller terms, in the version this site shows */
export const acceptSellerTerms = () => api.post("/purchases/seller/terms", { version: SELLER_TERMS_VERSION }).then((r) => r.data);
export const startPayoutSetup = () => api.post("/purchases/seller/onboard").then((r) => r.data.url);
export const getPayoutDashboard = () => api.post("/purchases/seller/dashboard").then((r) => r.data.url);
/** Which licences are on sale and their prices in dollars, e.g. { BASIC: 25, EXCLUSIVE: 0 } (0 = off) */
export const updateListing = (postId, prices) =>
  api.put(`/purchases/posts/${postId}/listing`, { prices }).then((r) => r.data);
/** Your share of these posts' sales: [{ postId, percent, tiers: [{ name, priceCents, yourCents }] }] */
export const getMySplits = (postIds) =>
  postIds.length ? api.get("/purchases/my-splits", { params: { ids: postIds.join(",") } }).then((r) => r.data) : Promise.resolve([]);
/** Posts you uploaded for sale, newest first, including ones off sale */
export const getMyListings = (page = 0, size = 20) =>
  api.get("/purchases/seller/listings", { params: { page, size } }).then((r) => r.data);
export const getMySales = (page = 0, size = 20) =>
  api.get("/purchases/seller/sales", { params: { page, size } }).then((r) => r.data);

// Buyers
/** The licences on sale for a post, with prices, files and terms */
export const getListing = (postId) => api.get(`/purchases/quote/${postId}`).then((r) => r.data);
export const startCheckout = (postId, tier) =>
  api.post(`/purchases/checkout/${postId}`, null, { params: { tier } }).then((r) => r.data.url);
/** Backing out of checkout frees an exclusive for other buyers */
export const releaseCheckout = (postId) => api.post(`/purchases/checkout/${postId}/release`).then((r) => r.data);
export const getOwned = (postIds) =>
  postIds.length ? api.get("/purchases/owned", { params: { ids: postIds.join(",") } }).then((r) => r.data) : Promise.resolve([]);
/** The licences and files you have for one post: { author, tiers, files } */
export const getOwnership = (postId) => api.get(`/purchases/owned/${postId}`).then((r) => r.data);
export const getMyPurchases = (page = 0, size = 20) =>
  api.get("/purchases/mine", { params: { page, size } }).then((r) => r.data);
export const reportPurchase = (postId, reason, details) =>
  api.post(`/purchases/report/${postId}`, { reason, details }).then((r) => r.data);

export const FILE_LABELS = { MP3: "MP3", WAV: "WAV", STEMS: "Stems (ZIP)" };

function clickLink(href, fileName) {
  const link = document.createElement("a");
  link.href = href;
  link.rel = "noopener";
  if (fileName) link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
}

/** Starts a paid file download in the browser (the link works for 5 minutes). file: MP3 | WAV | STEMS */
export async function downloadPurchase(postId, file = "MP3") {
  const { data } = await api.get(`/purchases/download/${postId}`, { params: { file } });
  clickLink(data.url);
}

/** Saves the licence PDF for a purchase */
export async function downloadLicense(purchaseId, title) {
  let data;
  try {
    ({ data } = await api.get(`/purchases/license/${purchaseId}`, { responseType: "blob" }));
  } catch (err) {
    // Errors come back as a blob too; turn them back into { error } so saleError can read them
    if (err?.response?.data instanceof Blob) {
      try { err.response.data = JSON.parse(await err.response.data.text()); } catch { /* not JSON */ }
    }
    throw err;
  }
  const url = URL.createObjectURL(data);
  clickLink(url, `${(title || "beat").replace(/[\\/:*?"<>|]/g, "")} - licence.pdf`);
  setTimeout(() => URL.revokeObjectURL(url), 10000);
}
