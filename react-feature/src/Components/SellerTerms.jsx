import { useState } from "react";
import { acceptSellerTerms, saleError } from "../services/SalesService";
import "../Styling/SalesPages.css";

// "I agree to the seller terms" tick box. Creators do this once per version of
// the terms, before they can sell; the server records when.
function SellerTerms({ onAccepted }) {
  const [checked, setChecked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const agree = async () => {
    setBusy(true);
    setError(null);
    try {
      await acceptSellerTerms();
      onAccepted();
    } catch (err) {
      setError(saleError(err, "Couldn't save that. Try again."));
      setBusy(false);
    }
  };

  return (
    <div className="fm-seller-terms">
      <label className="fm-seller-terms__check">
        <input type="checkbox" checked={checked} onChange={(e) => setChecked(e.target.checked)} />
        <span>
          I agree to the <a href="/seller-terms" target="_blank" rel="noopener">seller terms</a>. I own what I sell, and it has no uncleared samples.
        </span>
      </label>
      <button type="button" className="fm-btn fm-btn--primary" onClick={agree} disabled={!checked || busy}>
        {busy ? "Saving…" : "Agree"}
      </button>
      {error && <p className="fm-field__error" role="alert">{error}</p>}
    </div>
  );
}

export default SellerTerms;
