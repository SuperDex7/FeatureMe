import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { appleWebClientId, signInWithApple } from "../services/appleSignIn";

// "Continue with Apple" (Apple's button style: white, Apple logo, system font), with an "or"
// line under it. Hidden until the server has the website's Apple sign-in id.
function AppleSignInButton({ signUp = false, onError, after = "/home" }) {
  const navigate = useNavigate();
  const [available, setAvailable] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    appleWebClientId().then((id) => alive && setAvailable(Boolean(id)));
    return () => { alive = false; };
  }, []);

  if (!available) return null;

  const press = async () => {
    if (busy) return;
    setBusy(true);
    onError?.("");
    const result = await signInWithApple();
    setBusy(false);
    if (result.chooseUsername) {
      navigate("/apple-username", { state: { ...result.chooseUsername, after } });
    } else if (result.ok) {
      navigate(after, { replace: true });
    } else if (result.ok === false) {
      onError?.(result.error);
    }
  };

  return (
    <div className="fm-apple">
      <button type="button" className="fm-apple__button" onClick={press} disabled={busy}>
        <svg viewBox="0 0 17 20" width="16" height="19" aria-hidden="true" focusable="false">
          <path fill="currentColor" d="M14.06 10.6c-.02-2.2 1.8-3.26 1.88-3.31-1.03-1.5-2.62-1.7-3.18-1.73-1.35-.14-2.64.8-3.33.8-.69 0-1.74-.78-2.87-.76-1.47.02-2.83.86-3.59 2.18-1.53 2.66-.39 6.6 1.1 8.75.73 1.05 1.6 2.24 2.73 2.2 1.1-.05 1.51-.71 2.84-.71 1.32 0 1.7.71 2.86.69 1.18-.02 1.93-1.07 2.65-2.13.84-1.22 1.18-2.4 1.2-2.46-.03-.01-2.3-.88-2.32-3.5zM11.88 4.13c.6-.73 1.01-1.75.9-2.76-.87.04-1.92.58-2.54 1.31-.56.65-1.05 1.69-.92 2.68.97.08 1.96-.49 2.56-1.23z" />
        </svg>
        {busy ? "Waiting for Apple…" : signUp ? "Sign up with Apple" : "Continue with Apple"}
      </button>
      <div className="fm-apple__or" aria-hidden="true"><span>or</span></div>
    </div>
  );
}

export default AppleSignInButton;
