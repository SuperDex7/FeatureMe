import { useEffect, useState } from "react";
import Icon from "../ui/Icon";
import { getLaunchEmails, sendLaunchEmails } from "../../services/AdminService";

const when = (iso) => new Date(iso).toLocaleString(undefined, {
  weekday: "short", month: "short", day: "numeric", hour: "numeric", minute: "2-digit", timeZoneName: "short",
});

/**
 * Before and at launch: how many people reserved a name, and the button that emails
 * them "FeatureMe is live" (only once it's open; each person gets it once).
 */
function LaunchEmails() {
  const [status, setStatus] = useState(null);
  const [failed, setFailed] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);
  const [error, setError] = useState(null);

  const load = () => getLaunchEmails().then(setStatus).catch(() => setFailed(true));
  useEffect(() => { load(); }, []);

  // Hidden once the launch is long done (nobody reserved, nothing waiting)
  if (status && !status.reserved && status.open) return null;

  const send = async () => {
    setBusy(true);
    setError(null);
    try {
      const { sending } = await sendLaunchEmails();
      setResult(sending);
      setConfirm(false);
      setTimeout(load, 3000);
    } catch (err) {
      setError(err.response?.data?.error || "Couldn't start sending. Try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-launch">
      <h2 id="fm-admin-launch" className="fm-sales__card-title"><Icon name="send" />Launch</h2>
      {failed && <p className="fm-sales__muted">Couldn&apos;t load this.</p>}
      {!status && !failed && <p className="fm-sales__muted">Loading…</p>}
      {status && (
        <>
          <div className="fm-admin__stats">
            <div><strong>{status.reserved}</strong><span>reserved a name</span></div>
            <div><strong>{status.waiting}</strong><span>waiting for the email</span></div>
          </div>
          <p className="fm-sales__muted">
            {status.open
              ? "FeatureMe is open."
              : `Opens ${status.launchAt ? when(status.launchAt) : "soon"}. Until then only admins and early access can log in; everyone else who signs up reserves their name.`}
          </p>
          {result !== null && (
            <p className="fm-admin__notice" role="status">
              {result === 0 ? "Nobody's waiting for it." : `Sending to ${result} ${result === 1 ? "person" : "people"}. It takes about a second each.`}
            </p>
          )}
          {status.sending && result === null && <p className="fm-sales__muted" role="status">Sending now…</p>}
          {error && <p className="fm-field__error" role="alert">{error}</p>}
          {status.open && status.waiting > 0 && result === null && !status.sending && (
            <div className="fm-admin__actions">
              {confirm ? (
                <>
                  <button type="button" className="fm-btn fm-btn--primary" disabled={busy} onClick={send}>
                    {busy ? "Starting…" : `Yes, email ${status.waiting} ${status.waiting === 1 ? "person" : "people"}`}
                  </button>
                  <button type="button" className="fm-btn fm-btn--secondary" disabled={busy} onClick={() => setConfirm(false)}>Cancel</button>
                </>
              ) : (
                <button type="button" className="fm-btn fm-btn--primary" onClick={() => setConfirm(true)}>
                  <Icon name="send" size={18} />Send &quot;FeatureMe is live&quot; email
                </button>
              )}
            </div>
          )}
          {!status.open && status.waiting > 0 && (
            <p className="fm-sales__muted">The &quot;FeatureMe is live&quot; email button appears here once it opens.</p>
          )}
        </>
      )}
    </section>
  );
}

export default LaunchEmails;
