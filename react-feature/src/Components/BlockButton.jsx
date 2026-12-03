import { useState } from "react";
import Dialog from "./ui/Dialog";
import Icon from "./ui/Icon";
import { blockUser, unblockUser, useBlocked } from "../services/blocks";
import { saleError } from "../services/SalesService";

/** Block or unblock someone. Blocking asks first and explains what it does. */
function BlockButton({ userName, onChange, className = "" }) {
  const blocked = useBlocked().has(userName);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const run = async (action) => {
    setBusy(true);
    setError(null);
    try {
      await action(userName);
      setConfirming(false);
      onChange?.(!blocked);
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
    } finally {
      setBusy(false);
    }
  };

  if (blocked) {
    return (
      <>
        <button type="button" className={`fm-btn fm-btn--secondary ${className}`} onClick={() => run(unblockUser)} disabled={busy}>
          {busy ? "Unblocking…" : "Unblock"}
        </button>
        {error && <p className="fm-field__error" role="alert">{error}</p>}
      </>
    );
  }

  return (
    <>
      <button type="button" className={`fm-btn fm-btn--secondary ${className}`} onClick={() => setConfirming(true)}>
        <Icon name="block" size={18} />Block
      </button>
      <Dialog
        open={confirming}
        onClose={() => !busy && setConfirming(false)}
        closeDisabled={busy}
        title={`Block @${userName}?`}
        size="sm"
        footer={(
          <>
            <button type="button" className="fm-btn fm-btn--secondary" onClick={() => setConfirming(false)} disabled={busy}>Cancel</button>
            <button type="button" className="fm-btn fm-btn--danger" onClick={() => run(blockUser)} disabled={busy}>
              {busy ? "Blocking…" : "Block"}
            </button>
          </>
        )}
      >
        <ul className="fm-block-info">
          <li>They won&apos;t be able to follow you, message you, comment on or like your posts, or feature you.</li>
          <li>You won&apos;t see their posts, comments or messages, and you stop following each other.</li>
          <li>They aren&apos;t told. You can unblock them any time.</li>
        </ul>
        {error && <p className="fm-field__error" role="alert">{error}</p>}
      </Dialog>
    </>
  );
}

export default BlockButton;
