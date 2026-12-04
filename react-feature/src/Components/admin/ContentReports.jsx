import { useState } from "react";
import useReportTabs from "../../hooks/useReportTabs";
import Icon from "../ui/Icon";
import {
  adminDeleteComment, closeContentReport, deletePost, getContentReports, recordContentReportAction, removeImage, timeOutUser,
} from "../../services/AdminService";
import { saleError } from "../../services/SalesService";
import { CONTENT_REPORT_REASONS, CONTENT_TYPE_LABELS } from "../../constants/reportReasons";

const REASON_LABELS = Object.fromEntries(Object.entries(CONTENT_REPORT_REASONS)
  .map(([type, list]) => [type, Object.fromEntries(list.map((r) => [r.value, r.label]))]));

const when = (iso) => (iso ? new Date(iso).toLocaleString(undefined, { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" }) : "");

/** Chat text, with file messages shown as a link */
function MessageText({ text }) {
  const url = text?.match(/\| FILE_URL:([^|]+)/)?.[1]?.trim();
  if (!url) return <>{text}</>;
  const name = text.match(/sent a file: ([^|]+)/)?.[1]?.trim() || "a file";
  return <>Sent a file: <a href={url} target="_blank" rel="noreferrer">{name}</a></>;
}

function Snapshot({ report }) {
  if (report.type === "MESSAGE" && report.context?.length) {
    return (
      <ol className="fm-admin__context" aria-label="The reported message and the ones before it">
        {report.context.map((m) => (
          <li key={m.id} className={m.id === report.targetId ? "is-reported" : ""}>
            <strong>@{m.sender}</strong> <span className="fm-sales__muted">{when(m.time)}</span>
            <div className="fm-admin__note"><MessageText text={m.text} /></div>
          </li>
        ))}
      </ol>
    );
  }
  return (
    <div className="fm-admin__snapshot">
      {(report.imageUrl || report.bannerUrl) && (
        <div className="fm-admin__images">
          {report.imageUrl && <a href={report.imageUrl} target="_blank" rel="noreferrer"><img src={report.imageUrl} alt="Their profile picture when reported" /></a>}
          {report.bannerUrl && <a href={report.bannerUrl} target="_blank" rel="noreferrer"><img src={report.bannerUrl} alt="Their banner when reported" className="is-banner" /></a>}
        </div>
      )}
      {report.text ? <p className="fm-admin__note">{report.text}</p> : !report.imageUrl && !report.bannerUrl && <p className="fm-sales__muted">Nothing written.</p>}
    </div>
  );
}

function link(report) {
  if (report.type === "PROFILE") return { href: `/profile/${report.ownerUserName}`, label: "Open their profile" };
  if (report.postId) return { href: `/post/${report.postId}`, label: report.type === "COMMENT" ? "Open the post it's on" : "Open the post" };
  return null;
}

function ContentReportItem({ report, onClosed }) {
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(null);
  const [confirm, setConfirm] = useState(null);
  const [error, setError] = useState(null);
  const open = report.status === "OPEN";
  const owner = report.ownerUserName ? `@${report.ownerUserName}` : "someone";

  // What's been done so far: saved on the report, so it's still shown after a reload
  const [done, setDone] = useState(report.actions || []);
  const doneKeys = new Set(done.map((a) => a.key));

  // Does one thing (delete, time out...). The report stays open, so several can be done.
  const act = async (a) => {
    setBusy(a.key);
    setError(null);
    try {
      await a.call();
      try {
        const saved = await recordContentReportAction(report.id, a.key, a.did);
        setDone((prev) => [...prev, saved]);
      } catch {
        // It was done; only remembering it failed
        setDone((prev) => [...prev, { key: a.key, did: a.did }]);
      }
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
    } finally {
      setBusy(null);
      setConfirm(null);
    }
  };

  // Closes it as resolved or dismissed, with what was done and the note
  const close = async (outcome) => {
    setBusy(outcome);
    setError(null);
    try {
      const text = [...done.map((a) => a.did), note.trim()].filter(Boolean).join(". ");
      await closeContentReport(report.id, outcome, text);
      onClosed(report.id);
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
      setBusy(null);
    }
  };

  const actions = [];
  if (report.type === "POST") actions.push({ key: "post", label: "Delete post", call: () => deletePost(report.targetId, note.trim()), did: "Deleted the post", confirm: true });
  if (report.type === "COMMENT") actions.push({ key: "comment", label: "Delete comment", call: () => adminDeleteComment(report.targetId, note.trim()), did: "Deleted the comment" });
  if (report.type === "PROFILE" && report.imageUrl) actions.push({ key: "pic", label: "Remove picture", call: () => removeImage(report.targetId, "profilePic", note.trim()), did: "Removed their picture" });
  if (report.type === "PROFILE" && report.bannerUrl) actions.push({ key: "banner", label: "Remove banner", call: () => removeImage(report.targetId, "banner", note.trim()), did: "Removed their banner" });
  if (report.ownerId) actions.push({ key: "timeout", label: `Time out ${owner} for 24 hours`, call: () => timeOutUser(report.ownerId, "DAY", note.trim()), did: `Timed out ${owner} for 24 hours` });
  const where = link(report);

  return (
    <li className="fm-admin__report">
      <div className="fm-admin__report-head">
        <span className="fm-sales__item-meta">
          <span className="fm-sales__item-title">
            {report.type === "PROFILE" ? `${owner}'s profile` : `A ${CONTENT_TYPE_LABELS[report.type]} by ${owner}`}
          </span>
          <span className="fm-sales__muted">reported by @{report.reporterUserName} · {when(report.createdAt)}</span>
        </span>
        <span className="fm-pill">{CONTENT_TYPE_LABELS[report.type]}</span>
      </div>
      <p className="fm-admin__reason"><strong>{REASON_LABELS[report.type]?.[report.reason] || report.reason}</strong></p>
      {report.details && <p className="fm-admin__details">{report.details}</p>}
      {/* A removed picture's file is gone, so don't show a broken image */}
      <Snapshot report={{
        ...report,
        imageUrl: doneKeys.has("pic") ? null : report.imageUrl,
        bannerUrl: doneKeys.has("banner") ? null : report.bannerUrl,
      }} />
      {where && <a className="fm-link-btn" href={where.href}>{where.label}</a>}
      {open && done.length > 0 && (
        <ul className="fm-admin__taken" aria-label="Done so far">
          {done.map((a, i) => (
            <li key={`${a.key}-${i}`}><Icon name="check" size={16} />{a.did}{a.by ? <span className="fm-sales__muted"> · @{a.by}</span> : null}</li>
          ))}
        </ul>
      )}
      {open ? (
        <div className="fm-admin__close">
          <textarea
            className="fm-input"
            rows={2}
            maxLength={1000}
            placeholder="Note for later (optional)"
            aria-label={`Note on the report about ${owner}`}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
          <div className="fm-sales__actions">
            {actions.filter((a) => !doneKeys.has(a.key)).map((a) => (
              <button
                key={a.key}
                type="button"
                className={`fm-btn ${a.key === "timeout" ? "fm-btn--secondary" : "fm-btn--danger"}`}
                disabled={busy !== null}
                onClick={() => (a.confirm && confirm !== a.key ? setConfirm(a.key) : act(a))}
              >
                {busy === a.key ? "Working…" : confirm === a.key ? `Yes, ${a.label.toLowerCase()} for good` : a.label}
              </button>
            ))}
            <button type="button" className="fm-btn fm-btn--primary" disabled={busy !== null} onClick={() => close("RESOLVED")}>
              <Icon name="check" size={18} />{busy === "RESOLVED" ? "Closing…" : "Resolved"}
            </button>
            <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null} onClick={() => close("DISMISSED")}>
              {busy === "DISMISSED" ? "Closing…" : "Dismiss"}
            </button>
          </div>
          {error && <p className="fm-field__error" role="alert">{error}</p>}
        </div>
      ) : (
        <p className="fm-sales__muted">
          {report.status === "RESOLVED" ? "Resolved" : "Dismissed"} by @{report.closedBy} {when(report.closedAt)}
          {report.note && <>: <span className="fm-admin__note">{report.note}</span></>}
        </p>
      )}
    </li>
  );
}

/** Reports of posts, comments, profiles and messages */
function ContentReports() {
  const { tab, switchTab, openCount, items, hasMore, state, loadMore, retry, removeOpen } = useReportTabs(getContentReports);

  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-content">
      <div className="fm-admin__section-head">
        <h2 id="fm-admin-content" className="fm-sales__card-title"><Icon name="flag" />Reported content</h2>
        <div className="fm-segmented" role="tablist" aria-label="Reported content">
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
          <p>Couldn&apos;t load reports.</p>
          <button type="button" className="fm-btn fm-btn--secondary" onClick={retry}>Try again</button>
        </div>
      ) : state === "ready" && items.length === 0 ? (
        <p className="fm-sales__muted">{tab === "open" ? "Nothing reported." : "No closed reports yet."}</p>
      ) : (
        <ul className="fm-admin__reports">
          {items.map((r) => (
            <ContentReportItem
              key={r.id}
              report={r}
              onClosed={removeOpen}
            />
          ))}
        </ul>
      )}
      {state === "loading" && <p className="fm-sales__muted">Loading…</p>}
      {hasMore && state === "ready" && (
        <button type="button" className="fm-btn fm-btn--secondary" onClick={loadMore}>Show more</button>
      )}
    </section>
  );
}

export default ContentReports;
