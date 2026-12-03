// Can this phone show the Buy section for licences?
//
// Licences are paid for on featureme.co (Stripe). App Store rules allow a link out to web
// checkout only on the US App Store (since May 2025); elsewhere an iPhone app may not show
// buttons, links or wording that point to buying outside Apple's in-app purchase. Google Play
// is handled the same way as before: Android links to the website.
//
// If Apple ever rejects the link, set IOS_WEB_CHECKOUT_LINK to false: iPhones then show
// no buying at all, everywhere.
import { Linking, Platform } from 'react-native';
import { WEBSITE_URL } from './api';

const IOS_WEB_CHECKOUT_LINK = true;
const IOS_LINK_STOREFRONTS = new Set(['US', 'USA']);

let cached = null; // Promise<'link' | 'none'>

async function storefrontCountry() {
  const iap = require('expo-iap');
  const lookup = iap.getStorefront();
  const timeout = new Promise((resolve) => setTimeout(() => resolve(null), 4000));
  const result = await Promise.race([lookup, timeout]);
  return typeof result === 'string' ? result.toUpperCase() : null;
}

/** 'link': show licences and a Buy on featureme.co button. 'none': show nothing about buying. */
export function getBuyMode() {
  if (cached) return cached;
  cached = (async () => {
    if (Platform.OS === 'android') return 'link';
    if (Platform.OS !== 'ios' || !IOS_WEB_CHECKOUT_LINK) return Platform.OS === 'web' ? 'link' : 'none';
    try {
      const country = await storefrontCountry();
      return country && IOS_LINK_STOREFRONTS.has(country) ? 'link' : 'none';
    } catch {
      return 'none'; // Not sure where they are: stay on the safe side
    }
  })();
  return cached;
}

/** Opens the post on the website in the browser, where they log in and pay */
export function openWebCheckout(postId) {
  return Linking.openURL(`${WEBSITE_URL}/post/${encodeURIComponent(postId)}`);
}
