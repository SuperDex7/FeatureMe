import { useEffect, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import Icon from "../Components/ui/Icon";
import AdminModeration from "../Components/admin/AdminModeration";
import ContentReports from "../Components/admin/ContentReports";
import { closeReport, getMoney, getNumbers, getReports } from "../services/AdminService";
import { formatCents, saleError } from "../services/SalesService";
import { REPORT_REASONS } from "../constants/reportReasons";
import "../Styling/SalesPages.css";
import "../Styling/AdminPage.css";

const TIER_NAMES = { BASIC: "Basic lease", PREMIUM: "Premium lease", STEMS: "Stems lease", EXCLUSIVE: "Exclusive rights" };
const REASON_LABELS = Object.fromEntries(REPORT_REASONS.map((r) => [r.value, r.label]));
const DISPUTE_REASONS = {
  fraudulent: "Says they didn't make it",
  product_not_received: "Says they didn't get it",
  product_unacceptable: "Says it wasn't as described",
  duplicate: "Says they were charged twice",
  subscription_canceled: "Says they canceled",
  credit_not_processed: "Says a refund was promised",
  general: "Other",
};
const DEFAULT_DASHBOARD = "https://dashboard.stripe.com";

const date = (iso) => (iso ? new Date(iso).toLocaleDateString(undefined, { month: "short", day: "numeric", year: "numeric" }) : "");
const isNotFound = (err) => err?.response?.status === 404;

function NotFound() {
  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <div className="fm-sales fm-admin">
          <div className="fm-card fm-sales__card fm-sales__empty">
            <p>Page not found.</p>
            <a href="/home" className="fm-btn fm-btn--secondary">Go home</a>
          </div>
        </div>
      </main>
      <Footer />
    </div>
  );
}

function ReportItem({ report, dashboard, onClosed }) {
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);
  const open = report.status === "OPEN";

  const close = async (outcome) => {
    setBusy(outcome);
    setError(null);
    try {
      await closeReport(report.id, outcome, note.trim());
      onClosed(report.id);
    } catch (err) {
      setError(saleError(err, "Couldn't close the report. Try again."));
      setBusy(null);
    }
  };

  return (
    <li className="fm-admin__report">
      <div className="fm-admin__report-head">
        <span className="fm-sales__item-meta">
          <a href={`/post/${report.postId}`} className="fm-sales__item-title">{report.postTitle || "Untitled"}</a>
          <span className="fm-sales__muted">
            @{report.reporterUserName} bought from @{report.sellerUserName}
            {report.tier && ` · ${TIER_NAMES[report.tier] || report.tier}`}
            {report.paidCents > 0 && ` · paid ${formatCents(report.paidCents)}`}
            {` · reported ${date(report.createdAt)}`}
          </span>
        </span>
        {report.saleStatus && report.saleStatus !== "PAID" && (
          <span className="fm-pill">{report.saleStatus === "REFUNDED" ? "Refunded" : "Disputed"}</span>
        )}
      </div>
      <p className="fm-admin__reason"><strong>{REASON_LABELS[report.reason] || report.reason}</strong></p>
      {report.details && <p className="fm-admin__details">{report.details}</p>}
      {report.paymentIntentId && (
        <a className="fm-link-btn" href={`${dashboard}/payments/${report.paymentIntentId}`} target="_blank" rel="noreferrer">
          Open the payment in Stripe (refund from there)
        </a>
      )}
      {open ? (
        <div className="fm-admin__close">
          <textarea
            className="fm-input"
            rows={2}
            maxLength={1000}
            placeholder="Note for later, e.g. refunded, or why nothing was wrong (optional)"
            aria-label={`Note on the report about ${report.postTitle || "Untitled"}`}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
          <div className="fm-sales__actions">
            <button type="button" className="fm-btn fm-btn--primary" onClick={() => close("RESOLVED")} disabled={busy !== null}>
              <Icon name="check" size={18} />{busy === "RESOLVED" ? "Saving…" : "Resolved"}
            </button>
            <button type="button" className="fm-btn fm-btn--secondary" onClick={() => close("DISMISSED")} disabled={busy !== null}>
              {busy === "DISMISSED" ? "Saving…" : "Dismiss"}
            </button>
          </div>
          {error && <p className="fm-field__error" role="alert">{error}</p>}
        </div>
      ) : (
        <p className="fm-sales__muted">
          {report.status === "RESOLVED" ? "Resolved" : "Dismissed"} by @{report.closedBy} on {date(report.closedAt)}
          {report.note && <>: <span className="fm-admin__note">{report.note}</span></>}
        </p>
      )}
    </li>
  );
}

function StuckList({ items, empty, dashboard }) {
  if (items.length === 0) return <p className="fm-sales__muted"><Icon name="check" size={16} /> {empty}</p>;
  return (
    <ul className="fm-sales__list">
      {items.map((s) => (
        <li key={`${s.purchaseId}-${s.userName}`} className="fm-sales__item">
          <span className="fm-sales__item-meta">
            <a href={`/post/${s.postId}`} className="fm-sales__item-title">{s.postTitle || "Untitled"}</a>
            <span className="fm-sales__muted">@{s.userName} · sold {date(s.soldAt)}</span>
          </span>
          <strong>{formatCents(s.cents)}</strong>
          {s.paymentIntentId && (
            <a className="fm-btn fm-btn--secondary" href={`${dashboard}/payments/${s.paymentIntentId}`} target="_blank" rel="noreferrer">Stripe</a>
          )}
        </li>
      ))}
    </ul>
  );
}

function change(week) {
  const diff = week.thisWeek - week.lastWeek;
  if (diff === 0) return "same as last week";
  return `${diff > 0 ? "+" : ""}${diff} on last week`;
}

/** New people, posts and sales in the last 7 days, against the 7 before */
function ThisWeek() {
  const [numbers, setNumbers] = useState(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    getNumbers().then(setNumbers).catch(() => setFailed(true));
  }, []);
  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-week">
      <h2 id="fm-admin-week" className="fm-sales__card-title"><Icon name="chart" />This week</h2>
      {failed && <p className="fm-sales__muted">Couldn&apos;t load the numbers.</p>}
      {!numbers && !failed && <p className="fm-sales__muted">Loading…</p>}
      {numbers && (
        <>
          <div className="fm-admin__stats">
            <div><strong>{numbers.newUsers.thisWeek}</strong><span>new people</span><span>{change(numbers.newUsers)}</span></div>
            <div><strong>{numbers.newPosts.thisWeek}</strong><span>new posts</span><span>{change(numbers.newPosts)}</span></div>
            <div><strong>{numbers.sales.thisWeek}</strong><span>{numbers.sales.thisWeek === 1 ? "sale" : "sales"}</span><span>{change(numbers.sales)}</span></div>
          </div>
          <p className="fm-sales__muted">
            {numbers.users} people and {numbers.posts} posts in all
            {(numbers.banned > 0 || numbers.timedOut > 0) && ` · ${numbers.banned} banned, ${numbers.timedOut} timed out`}
          </p>
        </>
      )}
    </section>
  );
}

function AdminPage() {
  const [tab, setTab] = useState("open");
  const [reports, setReports] = useState([]);
  const [openCount, setOpenCount] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [page, setPage] = useState(0);
  const [reportsState, setReportsState] = useState("loading"); // loading | ready | error
  const [money, setMoney] = useState(null);
  const [moneyState, setMoneyState] = useState("loading");
  const [notFound, setNotFound] = useState(false);

  const loadReports = (status, nextPage) => {
    setReportsState("loading");
    getReports(status, nextPage)
      .then((data) => {
        setReports((prev) => (nextPage === 0 ? data.items : [...prev, ...data.items]));
        setOpenCount(data.openCount);
        setHasMore(data.hasMore);
        setPage(nextPage);
        setReportsState("ready");
      })
      .catch((err) => (isNotFound(err) ? setNotFound(true) : setReportsState("error")));
  };

  const loadMoney = () => {
    setMoneyState("loading");
    getMoney()
      .then((data) => { setMoney(data); setMoneyState("ready"); })
      .catch((err) => (isNotFound(err) ? setNotFound(true) : setMoneyState("error")));
  };

  useEffect(() => {
    loadReports("open", 0);
    loadMoney();
  }, []);

  const switchTab = (next) => {
    if (next === tab) return;
    setTab(next);
    setReports([]);
    loadReports(next, 0);
  };

  const onClosed = (id) => {
    setReports((prev) => prev.filter((r) => r.id !== id));
    setOpenCount((n) => Math.max(0, n - 1));
  };

  if (notFound) return <NotFound />;

  const dashboard = money?.stripeDashboard || DEFAULT_DASHBOARD;
  const totals = money?.last30Days;

  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <div className="fm-sales fm-admin">
          <header className="fm-sales__intro">
            <h1 className="fm-sales__title">Admin</h1>
            <p className="fm-sales__subtitle">Buyer reports, moderation and payments that need a look. Refunds are done in Stripe.</p>
          </header>

          <ThisWeek />

          <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-reports">
            <div className="fm-admin__section-head">
              <h2 id="fm-admin-reports" className="fm-sales__card-title"><Icon name="bag" />Buyer reports</h2>
              <div className="fm-segmented" role="tablist" aria-label="Buyer reports">
                {[["open", `Open (${openCount})`], ["closed", "Closed"]].map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    role="tab"
                    aria-selected={tab === key}
                    className={`fm-segment${tab === key ? " is-active" : ""}`}
                    onClick={() => switchTab(key)}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
            {reportsState === "error" ? (
              <div role="alert">
                <p>Couldn&apos;t load reports.</p>
                <button type="button" className="fm-btn fm-btn--secondary" onClick={() => loadReports(tab, 0)}>Try again</button>
              </div>
            ) : reportsState === "ready" && reports.length === 0 ? (
              <p className="fm-sales__muted">{tab === "open" ? "No open reports." : "No closed reports yet."}</p>
            ) : (
              <ul className="fm-admin__reports">
                {reports.map((r) => <ReportItem key={r.id} report={r} dashboard={dashboard} onClosed={onClosed} />)}
              </ul>
            )}
            {reportsState === "loading" && <p className="fm-sales__muted">Loading…</p>}
            {hasMore && reportsState === "ready" && (
              <button type="button" className="fm-btn fm-btn--secondary" onClick={() => loadReports(tab, page + 1)}>Show more</button>
            )}
          </section>

          <ContentReports />

          <AdminModeration />

          <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-money">
            <h2 id="fm-admin-money" className="fm-sales__card-title"><Icon name="wallet" />Money</h2>
            {moneyState === "loading" && <p className="fm-sales__muted">Loading…</p>}
            {moneyState === "error" && (
              <div role="alert">
                <p>Couldn&apos;t load payments.</p>
                <button type="button" className="fm-btn fm-btn--secondary" onClick={loadMoney}>Try again</button>
              </div>
            )}
            {moneyState === "ready" && money && (
              <>
                <h3 className="fm-admin__subhead">Last 30 days</h3>
                <div className="fm-admin__stats">
                  <div><strong>{totals.sales}</strong><span>{totals.sales === 1 ? "sale" : "sales"}</span></div>
                  <div><strong>{formatCents(totals.buyersPaidCents)}</strong><span>buyers paid</span></div>
                  <div><strong>{formatCents(totals.creatorsCents)}</strong><span>creators&apos; part</span></div>
                  <div><strong>{formatCents(totals.featureMeCents)}</strong><span>FeatureMe&apos;s cut</span></div>
                  <div><strong>{totals.refunds}</strong><span>refunded</span></div>
                  <div><strong>{totals.disputes}</strong><span>disputed</span></div>
                </div>
                <p className="fm-sales__muted">
                  {formatCents(totals.onHoldCents)} of creators&apos; money is waiting out the {money.payoutHoldDays}-day hold (any date).
                </p>

                <h3 className="fm-admin__subhead">Open disputes</h3>
                {money.disputesUnavailable ? (
                  <p className="fm-field__error" role="alert">Couldn&apos;t reach Stripe for disputes. <a href={`${dashboard}/disputes`} target="_blank" rel="noreferrer">Check them in Stripe</a>.</p>
                ) : money.disputes.length === 0 ? (
                  <p className="fm-sales__muted"><Icon name="check" size={16} /> No open disputes.</p>
                ) : (
                  <ul className="fm-sales__list">
                    {money.disputes.map((d) => (
                      <li key={d.id} className="fm-sales__item">
                        <span className="fm-sales__item-meta">
                          <span className="fm-sales__item-title">{d.postTitle || "A sale"}{d.buyerUserName && ` · @${d.buyerUserName}`}</span>
                          <span className="fm-sales__muted">
                            {DISPUTE_REASONS[d.reason] || d.reason}
                            {d.dueBy && <> · <strong>respond by {date(d.dueBy)}</strong></>}
                            {d.status.includes("under_review") && " · evidence sent, waiting on the bank"}
                          </span>
                        </span>
                        <strong>{formatCents(d.amountCents)}</strong>
                        <a className="fm-btn fm-btn--secondary" href={`${dashboard}/disputes/${d.id}`} target="_blank" rel="noreferrer">Respond in Stripe</a>
                      </li>
                    ))}
                  </ul>
                )}

                <h3 className="fm-admin__subhead">Creator payments overdue</h3>
                <p className="fm-sales__muted">Sent automatically every hour once the hold is over. Listed here when one is a day late, usually because the creator&apos;s Stripe account can&apos;t receive money.</p>
                <StuckList items={money.overdue} empty="Everyone's been paid on time." dashboard={dashboard} />

                <h3 className="fm-admin__subhead">Refunds not taken back from creators</h3>
                <p className="fm-sales__muted">After a refund, money already sent to creators is taken back automatically, retried every hour.</p>
                <StuckList items={money.notTakenBack} empty="Nothing waiting to be taken back." dashboard={dashboard} />
              </>
            )}
          </section>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default AdminPage;
