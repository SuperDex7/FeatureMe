import { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { askApple, finishSignIn, socialConfig } from "../services/socialSignIn";
import GoogleSignInButton from "./GoogleSignInButton";

// "Continue with Apple" and Google's "Continue with Google", with an "or" line under them.
// Each shows once the server has its client ID.
function SocialSignInButtons({ signUp = false, onError, after = "/home" }) {
  const navigate = useNavigate();
  const [apple, setApple] = useState(false);
  const [google, setGoogle] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    socialConfig().then((c) => alive && setApple(Boolean(c.appleWebClientId)));
    return () => { alive = false; };
  }, []);

  const done = useCallback((result) => {
    setBusy(false);
    if (result.chooseUsername) {
      navigate("/choose-username", { state: { ...result.chooseUsername, after } });
    } else if (result.ok) {
      navigate(after, { replace: true });
    } else if (result.ok === false) {
      onError?.(result.error);
    }
  }, [navigate, after, onError]);

  const pressApple = async () => {
    if (busy) return;
    setBusy(true);
    onError?.("");
    let body;
    try {
      body = await askApple();
    } catch (err) {
      setBusy(false);
      onError?.(err?.message === "Sign in with Apple isn't available yet." ? err.message : "Sign in with Apple didn't work. Try again.");
      return;
    }
    if (!body) {
      setBusy(false);
      return;
    }
    done(await finishSignIn("apple", body));
  };

  const onGoogle = useCallback(async (idToken) => {
    if (!idToken) return;
    setBusy(true);
    onError?.("");
    done(await finishSignIn("google", { idToken }));
  }, [done, onError]);

  return (
    <div className="fm-social" style={apple || google ? undefined : { display: "none" }}>
      {apple && (
        <button type="button" className="fm-apple__button" onClick={pressApple} disabled={busy}>
          <svg viewBox="0 0 17 20" width="16" height="19" aria-hidden="true" focusable="false">
            <path fill="currentColor" d="M14.06 10.6c-.02-2.2 1.8-3.26 1.88-3.31-1.03-1.5-2.62-1.7-3.18-1.73-1.35-.14-2.64.8-3.33.8-.69 0-1.74-.78-2.87-.76-1.47.02-2.83.86-3.59 2.18-1.53 2.66-.39 6.6 1.1 8.75.73 1.05 1.6 2.24 2.73 2.2 1.1-.05 1.51-.71 2.84-.71 1.32 0 1.7.71 2.86.69 1.18-.02 1.93-1.07 2.65-2.13.84-1.22 1.18-2.4 1.2-2.46-.03-.01-2.3-.88-2.32-3.5zM11.88 4.13c.6-.73 1.01-1.75.9-2.76-.87.04-1.92.58-2.54 1.31-.56.65-1.05 1.69-.92 2.68.97.08 1.96-.49 2.56-1.23z" />
          </svg>
          {signUp ? "Sign up with Apple" : "Continue with Apple"}
        </button>
      )}
      <GoogleSignInButton text={signUp ? "signup_with" : "continue_with"} onIdToken={onGoogle} onShown={setGoogle} />
      <div className="fm-apple__or" aria-hidden="true"><span>or</span></div>
    </div>
  );
}

export default SocialSignInButtons;
