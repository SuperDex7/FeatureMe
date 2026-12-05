// Buying licences in the app.
//
// iPhone: leases are bought with Apple in-app purchase (Apple requires it for digital goods).
// The creator gets the same as on the website; the App Store price is a little higher to cover
// Apple's commission. Exclusives aren't sold in the app.
//
// On the US App Store, Apple also allows a link to buy on the website (since May 2025), where
// prices are lower. Elsewhere the app may not point to buying outside the App Store at all.
// If Apple ever rejects the link, set IOS_WEB_CHECKOUT_LINK to false.
//
// In-app buying is switched off for launch (IOS_IN_APP_LICENCES): Apple decides refunds,
// creators wait 45 days, and FeatureMe pays them before Apple pays FeatureMe. To turn it on,
// set it to true here and APPLE_LICENCES_ENABLED=true on the server, create the products in
// App Store Connect, and add the in-app wording back to the seller and buyer terms.
import { Linking, Platform } from 'react-native';
import api, { WEBSITE_URL } from './api';
import iapService from './iapService';

const IOS_IN_APP_LICENCES = false;
const IOS_WEB_CHECKOUT_LINK = true;
const IOS_LINK_STOREFRONTS = new Set(['US', 'USA']);

let cached = null; // Promise<{ inApp: boolean, webLink: boolean }>

async function storefrontCountry() {
  const iap = require('expo-iap');
  const lookup = iap.getStorefront();
  const timeout = new Promise((resolve) => setTimeout(() => resolve(null), 4000));
  const result = await Promise.race([lookup, timeout]);
  return typeof result === 'string' ? result.toUpperCase() : null;
}

/**
 * inApp: leases can be bought with Apple in-app purchase.
 * webLink: a "buy on featureme.co" link may be shown (US App Store, Android, web preview).
 */
export function getBuyMode() {
  if (cached) return cached;
  cached = (async () => {
    if (Platform.OS !== 'ios') return { inApp: false, webLink: true };
    let webLink = false;
    if (IOS_WEB_CHECKOUT_LINK) {
      try {
        const country = await storefrontCountry();
        webLink = Boolean(country && IOS_LINK_STOREFRONTS.has(country));
      } catch {
        webLink = false; // Not sure where they are: stay on the safe side
      }
    }
    return { inApp: IOS_IN_APP_LICENCES, webLink };
  })();
  return cached;
}

/** Opens the post on the website in the browser, where they log in and pay */
export function openWebCheckout(postId) {
  return Linking.openURL(`${WEBSITE_URL}/post/${encodeURIComponent(postId)}`);
}

/**
 * The leases that can be bought in the app, with the App Store's price for each.
 * Returns { [tier]: { productId, price } } (price is localized, e.g. "$24.99").
 */
export async function getInAppPrices(postId) {
  const { data } = await api.get(`/purchases/apple/quote/${encodeURIComponent(postId)}`);
  const tiers = Array.isArray(data) ? data : [];
  if (!tiers.length) return {};
  let prices = {};
  try {
    prices = await iapService.loadLicencePrices(tiers.map((t) => t.productId));
  } catch {
    prices = {};
  }
  const result = {};
  tiers.forEach((t) => {
    // Only licences whose product exists in the App Store can be bought
    if (prices[t.productId]) result[t.tier] = { productId: t.productId, price: prices[t.productId] };
  });
  return result;
}

/**
 * Buys a lease with Apple. Resolves { success: true } when the licence is yours,
 * { cancelled: true } if they closed the sheet, { pending: true } for Ask to Buy.
 */
export async function buyInApp(postId, tier) {
  const { data: offer } = await api.post(`/purchases/apple/offer/${encodeURIComponent(postId)}`, null, { params: { tier } });
  return iapService.purchaseLicence(offer.productId, offer.appAccountToken);
}

/** The licences and files you have for a post: { author, tiers, files } */
export const getOwnership = (postId) =>
  api.get(`/purchases/owned/${encodeURIComponent(postId)}`).then((r) => r.data);

/** A short-lived link to one of your licensed files (MP3, WAV or STEMS) */
export const getLicensedFile = (postId, file) =>
  api.get(`/purchases/download/${encodeURIComponent(postId)}`, { params: { file } }).then((r) => r.data);

/** Finishes in-app licence purchases that were paid but not delivered (call once logged in) */
export function finishPendingPurchases() {
  return iapService.deliverUnfinishedLicences();
}
