import { useState } from "react";
import Dialog from "../ui/Dialog";
import Icon from "../ui/Icon";
import { removeImage } from "../../services/AdminService";
import { saleError } from "../../services/SalesService";

const WHAT = { profilePic: "profile picture", banner: "banner" };

/** Admins only: take down someone's profile picture or banner (they go back to the default) */
function AdminProfileTools({ user, onRemoved }) {
  const [which, setWhich] = useState(null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const close = () => {
    if (busy) return;
    setWhich(null);
    setReason("");
    setError(null);
  };

  const remove = async () => {
    setBusy(true);
    setError(null);
    try {
      await removeImage(user.id, which, reason.trim());
      onRemoved(which);
      setBusy(false);
      close();
    } catch (err) {
      setError(saleError(err, "Couldn't remove it. Try again."));
      setBusy(false);
    }
  };

  if (!user.profilePic && !user.banner) return null;
  return (
    <>
      {user.profilePic && (
        <button type="button" className="fm-btn fm-btn--danger" onClick={() => setWhich("profilePic")}>
          <Icon name="trash" size={18} />Remove picture (admin)
        </button>
      )}
      {user.banner && (
        <button type="button" className="fm-btn fm-btn--danger" onClick={() => setWhich("banner")}>
          <Icon name="trash" size={18} />Remove banner (admin)
        </button>
      )}
      <Dialog
        open={which !== null}
        onClose={close}
        closeDisabled={busy}
        title={`Remove @${user.userName}'s ${WHAT[which] || ""}?`}
        size="sm"
        footer={(
          <>
            <button type="button" className="fm-btn fm-btn--secondary" onClick={close} disabled={busy}>Cancel</button>
            <button type="button" className="fm-btn fm-btn--danger" onClick={remove} disabled={busy}>
              {busy ? "Removing…" : `Remove ${WHAT[which] || ""}`}
            </button>
          </>
        )}
      >
        <p>It&apos;s deleted for good and replaced with the default. They can upload a new one.</p>
        <input
          className="fm-input"
          maxLength={500}
          placeholder="Reason (optional, only admins see it)"
          aria-label="Reason"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />
        {error && <p className="fm-field__error" role="alert">{error}</p>}
      </Dialog>
    </>
  );
}

export default AdminProfileTools;
