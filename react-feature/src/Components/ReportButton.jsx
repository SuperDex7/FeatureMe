import { useId, useState } from "react";
import Dialog from "./ui/Dialog";
import Icon from "./ui/Icon";
import { reportContent } from "../services/ReportService";
import { saleError } from "../services/SalesService";
import { CONTENT_REPORT_REASONS } from "../constants/reportReasons";

/**
 * "Report" on a post, comment, profile or message. Opens a short form; reports
 * go to FeatureMe's admins. Don't render it for your own things or when logged out.
 *
 * subject: what's being reported, in words ("this comment", "@name's profile")
 * iconOnly: a small flag button (comments, messages)
 */
function ReportButton({ type, targetId, subject, iconOnly = false, className = "" }) {
  const id = useId();
  const reasons = CONTENT_REPORT_REASONS[type];
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState(reasons[0].value);
  const [details, setDetails] = useState("");
  const [state, setState] = useState("idle"); // idle | sending | sent
  const [error, setError] = useState(null);

  const close = () => {
    if (state === "sending") return;
    setOpen(false);
    if (state === "sent") {
      setState("idle");
      setDetails("");
      setReason(reasons[0].value);
    }
    setError(null);
  };

  const send = async () => {
    setState("sending");
    setError(null);
    try {
      await reportContent(type, targetId, reason, details.trim());
      setState("sent");
    } catch (err) {
      setError(saleError(err, "Couldn't send the report. Try again."));
      setState("idle");
    }
  };

  const label = `Report ${subject}`;
  return (
    <>
      <button
        type="button"
        className={iconOnly ? `fm-report-btn ${className}` : `fm-btn fm-btn--secondary ${className}`}
        onClick={() => setOpen(true)}
        aria-label={label}
        title={label}
      >
        <Icon name="flag" size={iconOnly ? 15 : 18} />
        {!iconOnly && "Report"}
      </button>
      <Dialog
        open={open}
        onClose={close}
        closeDisabled={state === "sending"}
        title={state === "sent" ? "Thanks for telling us" : label}
        size="sm"
        footer={state === "sent" ? (
          <button type="button" className="fm-btn fm-btn--primary" onClick={close}>Done</button>
        ) : (
          <>
            <button type="button" className="fm-btn fm-btn--secondary" onClick={close} disabled={state === "sending"}>Cancel</button>
            <button type="button" className="fm-btn fm-btn--primary" onClick={send} disabled={state === "sending"}>
              {state === "sending" ? "Sending…" : "Send report"}
            </button>
          </>
        )}
      >
        {state === "sent" ? (
          <p>We&apos;ll take a look. The person won&apos;t know who reported them.</p>
        ) : (
          <div className="fm-report-form">
            <fieldset className="fm-report-form__reasons">
              <legend className="fm-field__label">What&apos;s wrong?</legend>
              {reasons.map((r) => (
                <label key={r.value} className="fm-report-form__reason">
                  <input type="radio" name={`${id}-reason`} value={r.value} checked={reason === r.value} onChange={() => setReason(r.value)} />
                  {r.label}
                </label>
              ))}
            </fieldset>
            <label className="fm-field__label" htmlFor={`${id}-details`}>Anything else we should know? (optional)</label>
            <textarea
              id={`${id}-details`}
              className="fm-input"
              rows={3}
              maxLength={1000}
              value={details}
              onChange={(e) => setDetails(e.target.value)}
            />
            {error && <p className="fm-field__error" role="alert">{error}</p>}
          </div>
        )}
      </Dialog>
    </>
  );
}

export default ReportButton;
