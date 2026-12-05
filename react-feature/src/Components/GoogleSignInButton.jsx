import { useEffect, useRef, useState } from "react";
import { renderGoogleButton } from "../services/socialSignIn";

// Google's own "Sign in with Google" button (Google requires its look). Calls onIdToken
// with Google's ID token. Renders nothing until Google sign-in is set up.
// Its width is fixed when drawn: `width`, or the width of the sign-in panel it sits in
function panelWidth(element) {
  const panel = element?.closest(".fm-auth__panel");
  if (!panel) return undefined;
  const style = window.getComputedStyle(panel);
  return panel.clientWidth - parseFloat(style.paddingLeft || 0) - parseFloat(style.paddingRight || 0);
}

function GoogleSignInButton({ text = "continue_with", width, onIdToken, onShown }) {
  const box = useRef(null);
  const handler = useRef(onIdToken);
  const [shown, setShown] = useState(false);

  useEffect(() => {
    handler.current = onIdToken;
  }, [onIdToken]);

  useEffect(() => {
    let alive = true;
    const element = box.current;
    renderGoogleButton(element, {
      text,
      width: width || panelWidth(element),
      onIdToken: (token) => handler.current?.(token),
    }).then((ok) => {
      if (!alive) return;
      setShown(ok);
      onShown?.(ok);
    }).catch(() => {});
    return () => { alive = false; };
  }, [text, width, onShown]);

  return <div ref={box} className="fm-google" style={shown ? undefined : { display: "none" }} />;
}

export default GoogleSignInButton;
