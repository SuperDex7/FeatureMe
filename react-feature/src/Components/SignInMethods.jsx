import { useEffect, useState } from "react";
import { appleWebClientId, getSignInMethods, linkApple, unlinkApple } from "../services/appleSignIn";

/**
 * Sign in with Apple on or off (Edit profile > Account). Tells the page whether the
 * account has a password, so it can offer "Set a password" instead of "Change password".
 */
function SignInMethods({ onLoaded, refreshKey }) {
  const [methods, setMethods] = useState(null);
  const [webReady, setWebReady] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    let alive = true;
    getSignInMethods().then((m) => {
      if (!alive) return;
      setMethods(m);
      onLoaded?.(m);
    }).catch(() => {});
    appleWebClientId().then((id) => alive && setWebReady(Boolean(id)));
    return () => { alive = false; };
  }, [onLoaded, refreshKey]);

  // Nothing to show until Apple sign-in is set up for the website, unless it's already on
  if (!methods || (!webReady && !methods.apple)) return null;

  const reload = () => getSignInMethods().then((m) => { setMethods(m); onLoaded?.(m); });

  const turnOn = async () => {
    setBusy(true);
    setMessage("");
    try {
      if (await linkApple()) {
        await reload();
        setMessage("Sign in with Apple is on. You can log in with Apple as well.");
      }
    } catch (err) {
      setMessage(err.response?.data?.error || "Couldn't turn on Sign in with Apple. Try again.");
    } finally {
      setBusy(false);
    }
  };

  const turnOff = async () => {
    if (!methods.password) {
      setMessage("Apple is your only way to log in right now. Set a password below first.");
      return;
    }
    if (!window.confirm("Stop signing in with Apple? You'll log in with your email or username and password.")) return;
    setBusy(true);
    setMessage("");
    try {
      await unlinkApple();
      await reload();
    } catch (err) {
      setMessage(err.response?.data?.error || "Couldn't change that. Try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="fm-profile-edit__section">
      <div className="fm-profile-edit__section-head">
        <h3>Sign in with Apple</h3>
        {methods.apple ? (
          <button type="button" className="fm-btn fm-btn--secondary" onClick={turnOff} disabled={busy}>Turn off</button>
        ) : (
          <button type="button" className="fm-btn fm-btn--secondary" onClick={turnOn} disabled={busy || !webReady}>Turn on</button>
        )}
      </div>
      <p className="fm-field__hint">
        {methods.apple ? "On: you can log in with your Apple ID." : "Off: log in with Apple as well as your password."}
      </p>
      {message && <p className="fm-field__hint" role="status">{message}</p>}
    </section>
  );
}

export default SignInMethods;
