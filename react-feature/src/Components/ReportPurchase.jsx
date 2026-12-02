import { useId, useState } from "react";
import { reportPurchase, saleError } from "../services/SalesService";
import "../Styling/SalesPages.css";

const REPORT_REASONS = [
  { value: "WRONG_FILE", label: "Wrong, empty or broken file" },
  { value: "BAD_QUALITY", label: "Not the quality advertised" },
  { value: "NOT_THEIR_BEAT", label: "I don't think it's their beat" },
  { value: "OTHER", label: "Something else" },
];

// "Not what was advertised?" on something you bought
function ReportPurchase({ postId }) {
  const id = useId();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("WRONG_FILE");
  const [details, setDetails] = useState("");
  const [state, setState] = useState("idle"); // idle | sending | sent
  const [error, setError] = useState(null);

  const send = async (event) => {
    event.preventDefault();
    setState("sending");
    setError(null);
    try {
      await reportPurchase(postId, reason, details.trim());
      setState("sent");
    } catch (err) {
      setError(saleError(err, "Couldn't send the report. Try again."));
      setState("idle");
    }
  };

  if (state === "sent") {
    return <p className="fm-buy__note" role="status">Thanks. We&apos;ll look into it and refund you if the files aren&apos;t as advertised.</p>;
  }
  if (!open) {
    return <button type="button" className="fm-link-btn" onClick={() => setOpen(true)}>Not what was advertised?</button>;
  }
  return (
    <form className="fm-buy__report" onSubmit={send}>
      <label className="fm-field__label" htmlFor={id}>What&apos;s wrong?</label>
      <select id={id} className="fm-input" value={reason} onChange={(e) => setReason(e.target.value)}>
        {REPORT_REASONS.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
      </select>
      <textarea
        className="fm-input"
        rows={3}
        maxLength={2000}
        placeholder="Tell us more (optional)"
        aria-label="Details"
        value={details}
        onChange={(e) => setDetails(e.target.value)}
      />
      <div className="fm-buy__files">
        <button type="submit" className="fm-btn fm-btn--secondary" disabled={state === "sending"}>
          {state === "sending" ? "Sending…" : "Send report"}
        </button>
        <button type="button" className="fm-link-btn" onClick={() => setOpen(false)}>Cancel</button>
      </div>
      {error && <p className="fm-field__error" role="alert">{error}</p>}
    </form>
  );
}

export default ReportPurchase;
