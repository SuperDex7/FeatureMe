import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import Dialog from "./ui/Dialog";
import api, { checkLogin } from "../services/AuthService";

const MIN = 10;
const MAX = 2000;

// "Report a bug" (footer): goes to the admin page. Logged-out people can send one too
// (a login problem is a bug), with an optional email so we can reply.
function BugReportDialog({ open, onClose }) {
  const [text, setText] = useState("");
  const [email, setEmail] = useState("");
  const [trap, setTrap] = useState(""); // hidden; only bots fill it in
  const [loggedIn, setLoggedIn] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [sent, setSent] = useState(false);

  useEffect(() => {
    if (!open) return;
    setSent(false);
    setError("");
    checkLogin().then((state) => setLoggedIn(state === "in")).catch(() => setLoggedIn(false));
  }, [open]);

  const close = () => {
    if (busy) return;
    if (sent) setText("");
    onClose();
  };

  const send = async (event) => {
    event.preventDefault();
    if (text.trim().length < MIN) {
      setError("Tell us a bit more about what went wrong.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      await api.post("/bug-reports", {
        description: text.trim(),
        page: window.location.pathname + window.location.search,
        platform: "web",
        device: navigator.userAgent,
        contactEmail: loggedIn ? undefined : email.trim() || undefined,
        website: trap,
      });
      setSent(true);
      setText("");
      setEmail("");
    } catch (err) {
      setError(err.response?.data?.error || "Couldn't send that. Try again.");
    } finally {
      setBusy(false);
    }
  };

  if (!open) return null;
  // Drawn on top of the page, not inside the footer (so it doesn't take on the footer's styles)
  return createPortal(
    <Dialog
      open={open}
      onClose={close}
      title="Report a bug"
      size="sm"
      closeDisabled={busy}
      footer={sent ? (
        <button type="button" className="fm-btn fm-btn--primary" onClick={close}>Done</button>
      ) : (
        <>
          <button type="button" className="fm-btn fm-btn--secondary" onClick={close} disabled={busy}>Cancel</button>
          <button type="submit" form="fm-bug-form" className="fm-btn fm-btn--primary" disabled={busy || text.trim().length < MIN}>
            {busy ? "Sending…" : "Send"}
          </button>
        </>
      )}
    >
      {sent ? (
        <p role="status">Thanks! We got it and will take a look.</p>
      ) : (
        <form id="fm-bug-form" className="fm-auth__form" onSubmit={send} noValidate>
          <div className="fm-field">
            <label className="fm-field__label" htmlFor="fm-bug-text">What went wrong?</label>
            <textarea
              id="fm-bug-text"
              className="fm-input"
              rows={5}
              maxLength={MAX}
              value={text}
              onChange={(e) => { setText(e.target.value); setError(""); }}
              placeholder="What you did, what you expected, and what happened instead."
              data-autofocus
            />
            <span className="fm-field__hint">We&apos;ll also see which page you&apos;re on and your browser, to help us find it.</span>
          </div>
          {!loggedIn && (
            <div className="fm-field">
              <label className="fm-field__label" htmlFor="fm-bug-email">Your email (optional)</label>
              <input id="fm-bug-email" type="email" className="fm-input" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" />
              <span className="fm-field__hint">Only if you&apos;d like us to get back to you.</span>
            </div>
          )}
          <input
            type="text"
            name="website"
            value={trap}
            onChange={(e) => setTrap(e.target.value)}
            tabIndex={-1}
            autoComplete="off"
            aria-hidden="true"
            style={{ position: "absolute", left: "-10000px", width: 1, height: 1, opacity: 0 }}
          />
          {error && <p className="fm-field__error" role="alert">{error}</p>}
        </form>
      )}
    </Dialog>,
    document.body,
  );
}

export default BugReportDialog;
