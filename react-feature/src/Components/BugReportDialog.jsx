import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import Dialog from "./ui/Dialog";
import "./BugReportDialog.css";
import api, { checkLogin } from "../services/AuthService";

const MIN = 10;
const MAX = 2000;
const MAX_BYTES = 5 * 1024 * 1024;
const MAX_SIDE = 2000;

/**
 * Shrinks a picture to at most 2000px on its longest side, as a JPEG (PNGs stay PNG,
 * so text in a screenshot stays sharp, unless they're too big). Also turns HEIC from
 * Safari into something every browser shows.
 */
async function shrink(file) {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  canvas.getContext("2d").drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close?.();
  const toBlob = (type, quality) => new Promise((resolve) => canvas.toBlob(resolve, type, quality));
  let blob = file.type === "image/png" ? await toBlob("image/png") : null;
  if (!blob || blob.size > MAX_BYTES) blob = await toBlob("image/jpeg", 0.85);
  if (!blob || blob.size > MAX_BYTES) throw new Error("too big");
  return blob;
}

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
  const [shot, setShot] = useState(null); // { blob, url }
  const fileInput = useRef(null);

  const clearShot = () => setShot((old) => {
    if (old) URL.revokeObjectURL(old.url);
    return null;
  });

  const addShot = async (file) => {
    if (!file || !file.type.startsWith("image/")) {
      setError("That isn't a picture.");
      return;
    }
    setError("");
    try {
      const blob = await shrink(file);
      setShot((old) => {
        if (old) URL.revokeObjectURL(old.url);
        return { blob, url: URL.createObjectURL(blob) };
      });
    } catch {
      setError("Couldn't use that picture. Try a PNG or JPEG screenshot.");
    }
  };

  // Pasting a screenshot (Ctrl/Cmd+V) anywhere in the form adds it
  const onPaste = (event) => {
    if (!loggedIn) return;
    const item = [...(event.clipboardData?.items || [])].find((i) => i.type.startsWith("image/"));
    if (!item) return;
    event.preventDefault();
    addShot(item.getAsFile());
  };

  useEffect(() => {
    if (!open) return;
    setSent(false);
    setError("");
    checkLogin().then((state) => setLoggedIn(state === "in")).catch(() => setLoggedIn(false));
  }, [open]);

  const close = () => {
    if (busy) return;
    if (sent) setText("");
    clearShot();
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
      const fields = {
        description: text.trim(),
        page: window.location.pathname + window.location.search,
        platform: "web",
        device: navigator.userAgent,
        contactEmail: loggedIn ? undefined : email.trim() || undefined,
        website: trap,
      };
      if (shot && loggedIn) {
        const form = new FormData();
        Object.entries(fields).forEach(([key, value]) => value !== undefined && form.append(key, value));
        form.append("screenshot", shot.blob, shot.blob.type === "image/png" ? "screenshot.png" : "screenshot.jpg");
        await api.post("/bug-reports", form, { timeout: 60000 });
      } else {
        await api.post("/bug-reports", fields);
      }
      setSent(true);
      setText("");
      setEmail("");
      clearShot();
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
        <form id="fm-bug-form" className="fm-auth__form" onSubmit={send} onPaste={onPaste} noValidate>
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
          {loggedIn && (
            <div className="fm-field">
              <span className="fm-field__label">Screenshot (optional)</span>
              {shot ? (
                <div className="fm-bug__shot">
                  <img src={shot.url} alt="Your screenshot" />
                  <button type="button" className="fm-btn fm-btn--secondary" onClick={clearShot} disabled={busy}>Remove</button>
                </div>
              ) : (
                <button type="button" className="fm-btn fm-btn--secondary fm-bug__add" onClick={() => fileInput.current?.click()} disabled={busy}>
                  Add a screenshot
                </button>
              )}
              <input
                ref={fileInput}
                type="file"
                accept="image/png,image/jpeg,image/webp,image/heic"
                hidden
                onChange={(e) => { addShot(e.target.files?.[0]); e.target.value = ""; }}
              />
              <span className="fm-field__hint">Or paste one. Only we see it, and it&apos;s deleted once we&apos;ve dealt with your report (90 days at most).</span>
            </div>
          )}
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
