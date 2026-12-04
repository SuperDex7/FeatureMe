import { useCallback, useEffect, useState } from "react";
import { askApple, getSignInMethods, linkProvider, socialConfig, unlinkProvider } from "../services/socialSignIn";
import GoogleSignInButton from "./GoogleSignInButton";

const NAME = { apple: "Apple", google: "Google" };

/**
 * Sign in with Apple / Google on or off (Edit profile > Account). Tells the page whether the
 * account has a password, so it can offer "Set a password" instead of "Change password".
 */
function SignInMethods({ onLoaded, refreshKey }) {
  const [methods, setMethods] = useState(null);
  const [config, setConfig] = useState({ appleWebClientId: "", googleWebClientId: "" });
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  const show = useCallback((m) => {
    setMethods(m);
    onLoaded?.(m);
  }, [onLoaded]);

  useEffect(() => {
    let alive = true;
    getSignInMethods().then((m) => alive && show(m)).catch(() => {});
    socialConfig().then((c) => alive && setConfig(c));
    return () => { alive = false; };
  }, [show, refreshKey]);

  const linked = useCallback(async (provider, body) => {
    try {
      show(await linkProvider(provider, body));
      setMessage(`Sign in with ${NAME[provider]} is on. You can log in with ${NAME[provider]} as well.`);
    } catch (err) {
      setMessage(err.response?.data?.error || `Couldn't turn on Sign in with ${NAME[provider]}. Try again.`);
    } finally {
      setBusy(false);
    }
  }, [show]);

  const onGoogle = useCallback((idToken) => {
    if (!idToken) return;
    setBusy(true);
    setMessage("");
    linked("google", { idToken });
  }, [linked]);

  if (!methods) return null;
  const canApple = Boolean(config.appleWebClientId) || methods.apple;
  const canGoogle = Boolean(config.googleWebClientId) || methods.google;
  if (!canApple && !canGoogle) return null;

  const turnOnApple = async () => {
    setBusy(true);
    setMessage("");
    let body;
    try {
      body = await askApple();
    } catch {
      setBusy(false);
      setMessage("Couldn't turn on Sign in with Apple. Try again.");
      return;
    }
    if (!body) {
      setBusy(false);
      return;
    }
    linked("apple", body);
  };

  const turnOff = async (provider) => {
    const other = provider === "apple" ? methods.google : methods.apple;
    if (!methods.password && !other) {
      setMessage(`${NAME[provider]} is your only way to log in right now. Set a password below first.`);
      return;
    }
    if (!window.confirm(`Stop signing in with ${NAME[provider]}? You can still log in the other ways you have set up.`)) return;
    setBusy(true);
    setMessage("");
    try {
      show(await unlinkProvider(provider));
    } catch (err) {
      setMessage(err.response?.data?.error || "Couldn't change that. Try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="fm-profile-edit__section">
      <h3>Ways to log in</h3>
      {canApple && (
        <div className="fm-profile-edit__section-head">
          <span>Sign in with Apple: <strong>{methods.apple ? "On" : "Off"}</strong></span>
          {methods.apple ? (
            <button type="button" className="fm-btn fm-btn--secondary" onClick={() => turnOff("apple")} disabled={busy}>Turn off</button>
          ) : (
            <button type="button" className="fm-btn fm-btn--secondary" onClick={turnOnApple} disabled={busy || !config.appleWebClientId}>Turn on</button>
          )}
        </div>
      )}
      {canGoogle && (
        <div className="fm-profile-edit__section-head">
          <span>Sign in with Google: <strong>{methods.google ? "On" : "Off"}</strong></span>
          {methods.google ? (
            <button type="button" className="fm-btn fm-btn--secondary" onClick={() => turnOff("google")} disabled={busy}>Turn off</button>
          ) : (
            // Google only allows its own button to start sign-in
            <GoogleSignInButton text="continue_with" width={240} onIdToken={onGoogle} />
          )}
        </div>
      )}
      {message && <p className="fm-field__hint" role="status">{message}</p>}
    </section>
  );
}

export default SignInMethods;
