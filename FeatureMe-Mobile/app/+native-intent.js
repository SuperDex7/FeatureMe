// Every featureme.co link opens the app (apple-app-site-association matches "*").
// Map website paths to app screens; pages the app doesn't have open on the website.

const SAME = /^\/(feed|discover|messages|activity|login|signup|forgot-password|create-post|subscription)\/?$/;
const RENAMED = {
  '/home': '/feed',
  '/trending': '/discover',
  '/user-search': '/discover',
  '/pending-features': '/activity',
};
const WEBSITE_ONLY = /^\/(terms|privacy-policy|seller-terms|buyer-terms|selling|purchases|admin)\/?$/;

export function redirectSystemPath({ path }) {
  try {
    let p;
    if (/^https?:\/\//i.test(path)) {
      const url = new URL(path);
      if (!/^(www\.)?featureme\.co$/i.test(url.hostname)) return path;
      p = url.pathname;
    } else if (path.startsWith('/')) {
      p = path.split('?')[0];
    } else {
      return path; // featurememobile://... app links: expo-router handles them
    }
    if (p === '/' || p === '') return '/';
    if (SAME.test(p)) return p.replace(/\/$/, '');
    if (RENAMED[p.replace(/\/$/, '')]) return RENAMED[p.replace(/\/$/, '')];
    const post = p.match(/^\/post\/([^/]+)\/?$/);
    if (post) return `/post/${post[1]}`;
    const profile = p.match(/^\/profile\/([^/]+)\/?$/);
    if (profile) return `/profile/${profile[1]}`;
    if (WEBSITE_ONLY.test(p)) return `/open-website?path=${encodeURIComponent(p)}`;
    return '/';
  } catch {
    return '/';
  }
}
