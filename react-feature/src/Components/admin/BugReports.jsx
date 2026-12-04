import { useState } from "react";
import useReportTabs from "../../hooks/useReportTabs";
import Icon from "../ui/Icon";
import { closeBugReport, getBugReports } from "../../services/AdminService";
import { saleError } from "../../services/SalesService";

const when = (iso) => (iso ? new Date(iso).toLocaleString(undefined, { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" }) : "");

function BugReportItem({ report, onClosed }) {
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);
  const open = report.status === "OPEN";
  const who = report.reporterUserName ? `@${report.reporterUserName}` : "Someone logged out";

  const close = async (outcome) => {
    setBusy(outcome);
    setError(null);
    try {
      await closeBugReport(report.id, outcome, note.trim());
      onClosed(report.id);
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
      setBusy(null);
    }
  };

  return (
    <li className="fm-admin__report">
      <div className="fm-admin__report-head">
        <span className="fm-sales__item-meta">
          <span className="fm-sales__item-title">
            {report.reporterUserName ? <a href={`/profile/${report.reporterUserName}`}>{who}</a> : who}
          </span>
          <span className="fm-sales__muted">{when(report.createdAt)}{report.page ? <> · on <code>{report.page}</code></> : null}</span>
        </span>
        <span className="fm-pill">{report.platform === "ios" ? "iPhone app" : "Website"}</span>
      </div>
      <p className="fm-admin__details" style={{ whiteSpace: "pre-wrap" }}>{report.description}</p>
      {report.screenshotUrl && (
        <a className="fm-admin__screenshot" href={report.screenshotUrl} target="_blank" rel="noreferrer" title="Open the screenshot full size">
          <img src={report.screenshotUrl} alt={`Screenshot from ${who}`} loading="lazy" />
        </a>
      )}
      {(report.device || report.appVersion) && (
        <p className="fm-sales__muted">{[report.appVersion && `Version ${report.appVersion}`, report.device].filter(Boolean).join(" · ")}</p>
      )}
      {report.contactEmail && (
        <p className="fm-sales__muted">Reply to: <a href={`mailto:${report.contactEmail}`}>{report.contactEmail}</a></p>
      )}
      {open ? (
        <div className="fm-admin__close">
          <textarea
            className="fm-input"
            rows={2}
            maxLength={1000}
            placeholder="Note for later (optional)"
            aria-label={`Note on the bug report from ${who}`}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
          <div className="fm-sales__actions">
            <button type="button" className="fm-btn fm-btn--primary" disabled={busy !== null} onClick={() => close("FIXED")}>
              <Icon name="check" size={18} />{busy === "FIXED" ? "Saving…" : "Fixed"}
            </button>
            <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null} onClick={() => close("DISMISSED")}>
              {busy === "DISMISSED" ? "Saving…" : "Not a bug / dismiss"}
            </button>
          </div>
          {error && <p className="fm-field__error" role="alert">{error}</p>}
        </div>
      ) : (
        <p className="fm-sales__muted">
          {report.status === "FIXED" ? "Fixed" : "Dismissed"} by @{report.closedBy} {when(report.closedAt)}
          {report.note && <>: <span className="fm-admin__note">{report.note}</span></>}
        </p>
      )}
    </li>
  );
}

/** "Report a bug" reports from the website footer and the app's Settings */
function BugReports() {
  const { tab, switchTab, openCount, items, hasMore, state, loadMore, retry, removeOpen } = useReportTabs(getBugReports);

  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-bugs">
      <div className="fm-admin__section-head">
        <h2 id="fm-admin-bugs" className="fm-sales__card-title"><Icon name="bug" />Bug reports</h2>
        <div className="fm-segmented" role="tablist" aria-label="Bug reports">
          {[["open", `Open (${openCount})`], ["closed", "Closed"]].map(([key, label]) => (
            <button key={key} type="button" role="tab" aria-selected={tab === key}
              className={`fm-segment${tab === key ? " is-active" : ""}`} onClick={() => switchTab(key)}>
              {label}
            </button>
          ))}
        </div>
      </div>
      {state === "error" ? (
        <div role="alert">
          <p>Couldn&apos;t load bug reports.</p>
          <button type="button" className="fm-btn fm-btn--secondary" onClick={retry}>Try again</button>
        </div>
      ) : state === "ready" && items.length === 0 ? (
        <p className="fm-sales__muted">{tab === "open" ? "No open bug reports." : "No closed bug reports yet."}</p>
      ) : (
        <ul className="fm-admin__reports">
          {items.map((r) => <BugReportItem key={r.id} report={r} onClosed={removeOpen} />)}
        </ul>
      )}
      {state === "loading" && <p className="fm-sales__muted">Loading…</p>}
      {hasMore && state === "ready" && (
        <button type="button" className="fm-btn fm-btn--secondary" onClick={loadMore}>Show more</button>
      )}
    </section>
  );
}

export default BugReports;
