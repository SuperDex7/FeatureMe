import * as WebBrowser from 'expo-web-browser';
import { WEBSITE_URL } from '../services/api';
import { colors } from '../theme';

/** Opens a featureme.co page (terms, privacy policy, selling) in an in-app browser */
export function openWebsite(path) {
  return WebBrowser.openBrowserAsync(`${WEBSITE_URL}${path}`, {
    toolbarColor: colors.bar,
    controlsColor: colors.accent,
    presentationStyle: WebBrowser.WebBrowserPresentationStyle.PAGE_SHEET,
  }).catch(() => {});
}

export const openTerms = () => openWebsite('/terms');
export const openPrivacy = () => openWebsite('/privacy-policy');
