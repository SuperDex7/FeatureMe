// Sign in with Apple on the website, using Apple's own script (a popup).
// The server says whether it's set up (it needs the Services ID from the Apple Developer site);
// until then the button doesn't show.
import api from "./AuthService";

const SCRIPT = "https://appleid.cdn-apple.com/appleauth/static/jsapi/appleid/1/en_US/appleid.auth.js";

let configPromise = null;
/** The website's Apple sign-in id, or "" when it isn't set up */
export function appleWebClientId() {
  if (!configPromise) {
    configPromise = api.get("/user/auth/apple/config")
      .then(({ data }) => data?.webClientId || "")
      .catch(() => {
        configPromise = null; // try again next time
        return "";
      });
  }
  return configPromise;
}

let scriptPromise = null;
function loadScript() {
  if (window.AppleID) return Promise.resolve();
  if (!scriptPromise) {
    scriptPromise = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = SCRIPT;
      script.async = true;
      script.onload = resolve;
      script.onerror = () => {
        scriptPromise = null;
        reject(new Error("Couldn't load Sign in with Apple"));
      };
      document.head.appendChild(script);
    });
  }
  return scriptPromise;
}

/** Apple's popup. Returns { identityToken, authorizationCode, firstName, lastName }, or null if closed. */
async function askApple() {
  const clientId = await appleWebClientId();
  if (!clientId) throw new Error("Sign in with Apple isn't available yet.");
  await loadScript();
  window.AppleID.auth.init({
    clientId,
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

/**
 * Signs in (or up) with Apple. Returns { ok: true } (logged in, cookie set), { cancelled: true },
 * { chooseUsername: { ticket, suggested } } or { ok: false, error }.
 */
export async function signInWithApple() {
  let credential;
  try {
    credential = await askApple();
  } catch (error) {
    return { ok: false, error: error?.message === "Sign in with Apple isn't available yet." ? error.message : "Sign in with Apple didn't work. Try again." };
  }
  if (!credential) return { cancelled: true };
  try {
    const { data } = await api.post("/user/auth/apple", credential);
    if (data?.status === "choose-username") {
      return { chooseUsername: { ticket: data.ticket, suggested: data.suggestedUserName || "" } };
    }
    return { ok: true };
  } catch (error) {
    return { ok: false, error: error.response?.data?.error || "Sign in with Apple didn't work. Try again." };
  }
}

/** Finishes a new account with the username they picked (logs in: the server sets the cookie) */
export const finishAppleSignup = (ticket, userName) =>
  api.post("/user/auth/apple/create", { ticket, userName: userName.trim() });

/** { apple, password, email }: which ways the logged-in account can sign in */
export const getSignInMethods = () => api.get("/user/sign-in-methods").then((r) => r.data || {});

/** Adds Sign in with Apple to the logged-in account. False if they closed the popup. */
export async function linkApple() {
  const credential = await askApple();
  if (!credential) return false;
  await api.post("/user/apple/link", credential);
  return true;
}

export const unlinkApple = () => api.delete("/user/apple/link");
