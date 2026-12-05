// Versions of the seller and buyer terms pages. When a page's text changes,
// change its version here and in the server's SaleTerms.java together
// (creators then have to agree again before selling anything new).
export const SELLER_TERMS_VERSION = "2026-12-02";
export const BUYER_TERMS_VERSION = "2026-12-02";

/** "2026-12-02" -> "December 2, 2026" */
export const termsDate = (version) =>
  new Date(`${version}T00:00:00Z`).toLocaleDateString("en-US", { year: "numeric", month: "long", day: "numeric", timeZone: "UTC" });
