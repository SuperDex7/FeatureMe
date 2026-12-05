// Sign in with Apple and Sign in with Google on the website.
// Apple: Apple's script, in a popup. Google: Google's own "Sign in with Google" button
// (Google Identity Services), which hands back an ID token.
// The server says which are set up (their client IDs); until then the buttons don't show.
import api from "./AuthService";

const APPLE_SCRIPT = "https://appleid.cdn-apple.com/appleauth/static/jsapi/appleid/1/en_US/appleid.auth.js";
const GOOGLE_SCRIPT = "https://accounts.google.com/gsi/client";

let configPromise = null;
/** { appleWebClientId, googleWebClientId }: "" for any that isn't set up */
export function socialConfig() {
  if (!configPromise) {
    configPromise = api.get("/user/auth/social/config")
      .then(({ data }) => ({ appleWebClientId: data?.appleWebClientId || "", googleWebClientId: data?.googleWebClientId || "" }))
      .catch(() => {
        configPromise = null; // try again next time
        return { appleWebClientId: "", googleWebClientId: "" };
      });
  }
  return configPromise;
}

const scripts = {};
function loadScript(src) {
  if (!scripts[src]) {
    scripts[src] = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = src;
      script.async = true;
      script.onload = resolve;
      script.onerror = () => {
        delete scripts[src];
        reject(new Error("Couldn't load the sign-in button"));
      };
      document.head.appendChild(script);
    });
  }
  return scripts[src];
}

// ---- Apple --------------------------------------------------------------------

/** Apple's popup: the body the server wants, or null if it was closed */
export async function askApple() {
  const { appleWebClientId } = await socialConfig();
  if (!appleWebClientId) throw new Error("Sign in with Apple isn't available yet.");
  await loadScript(APPLE_SCRIPT);
  window.AppleID.auth.init({
    clientId: appleWebClientId,
    scope: "name email",
    // Must be one of the return URLs set for the Services ID; the popup reports back to this page
    redirectURI: `${window.location.origin}/login`,
    usePopup: true,
  });
  try {
    const result = await window.AppleID.auth.signIn();
    return {
      identityToken: result?.authorization?.id_token,
      authorizationCode: result?.authorization?.code,
      // Apple only shares the name the first time
      firstName: result?.user?.name?.firstName,
      lastName: result?.user?.name?.lastName,
    };
  } catch (error) {
    const code = error?.error || error?.message;
    if (code === "popup_closed_by_user" || code === "user_cancelled_authorize") return null;
    throw error;
  }
}

// ---- Google -------------------------------------------------------------------

// Google's script has one callback for the whole page: whichever button is on screen sets it
let googleCallback = null;
let googleInitialized = "";

/** Draws Google's button into `element`; `onIdToken(idToken)` runs when someone signs in with it */
export async function renderGoogleButton(element, { text = "continue_with", width, onIdToken }) {
  const { googleWebClientId } = await socialConfig();
  if (!googleWebClientId || !element) return false;
  await loadScript(GOOGLE_SCRIPT);
  if (googleInitialized !== googleWebClientId) {
    window.google.accounts.id.initialize({
      client_id: googleWebClientId,
      callback: (response) => googleCallback?.(response?.credential),
      ux_mode: "popup",
    });
    googleInitialized = googleWebClientId;
  }
  googleCallback = onIdToken;
  window.google.accounts.id.renderButton(element, {
    type: "standard",
    theme: "outline",
    size: "large",
    text,
    shape: "rectangular",
    logo_alignment: "center",
    width: Math.min(400, Math.max(200, Math.round(width || 320))),
  });
  return true;
}

// ---- Signing in ---------------------------------------------------------------

const NAME = { apple: "Apple", google: "Google" };

/**
 * Sends Apple's or Google's answer to the server. Returns { ok: true } (logged in, cookie set),
 * { chooseUsername: { ticket, suggested } } or { ok: false, error }.
 */
export async function finishSignIn(provider, body) {
  try {
    const { data } = await api.post(`/user/auth/${provider}`, body);
    if (data?.status === "choose-username") {
      return { chooseUsername: { ticket: data.ticket, suggested: data.suggestedUserName || "" } };
    }
    return { ok: true };
  } catch (error) {
    return { ok: false, error: error.response?.data?.error || `Sign in with ${NAME[provider]} didn't work. Try again.` };
  }
}

/** Finishes a new account with the username they picked (logs in: the server sets the cookie) */
export const finishSocialSignup = (ticket, userName) =>
  api.post("/user/auth/social/create", { ticket, userName: userName.trim() });

// ---- Settings: ways to sign in ----------------------------------------------

/** { apple, google, password, email }: which ways the logged-in account can sign in */
export const getSignInMethods = () => api.get("/user/sign-in-methods").then((r) => r.data || {});

/** Adds Apple or Google (body from askApple / Google's button) to the logged-in account; returns the new methods */
export const linkProvider = (provider, body) => api.post(`/user/${provider}/link`, body).then((r) => r.data);

export const unlinkProvider = (provider) => api.delete(`/user/${provider}/link`).then((r) => r.data);
