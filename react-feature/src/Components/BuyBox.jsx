import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import Icon from "./ui/Icon";
import {
  FILE_LABELS, downloadPurchase, formatCents, getListing, getOwnership, releaseCheckout, reportPurchase, saleError, startCheckout,
} from "../services/SalesService";
import "../Styling/SalesPages.css";

const TIER_ORDER = ["BASIC", "PREMIUM", "STEMS", "EXCLUSIVE"];
const REPORT_REASONS = [
  { value: "WRONG_FILE", label: "Wrong, empty or broken file" },
  { value: "BAD_QUALITY", label: "Not the quality advertised" },
  { value: "NOT_THEIR_BEAT", label: "I don't think it's their beat" },
  { value: "OTHER", label: "Something else" },
];

function timesBought(n) {
  if (!n) return "Be the first to buy a licence";
  return `Licensed ${n} ${n === 1 ? "time" : "times"}`;
}

// Licences for a post that's for sale. Purchases are recorded by Stripe's
// webhook, so coming back from checkout we wait for the server to confirm
// rather than trusting the URL.
function BuyBox({ post, currentUser, isOwner }) {
  const navigate = useNavigate();
  const [listing, setListing] = useState(null);
  const [owned, setOwned] = useState({ author: false, tiers: [], files: [] });
  const [selected, setSelected] = useState(null);
  const [openTerms, setOpenTerms] = useState(null);
  const [busy, setBusy] = useState(null); // "checkout" | file name
  const [error, setError] = useState(null);
  const [notice, setNotice] = useState(null); // confirming | confirmed | slow | canceled
  const [reporting, setReporting] = useState(false);
  const [report, setReport] = useState({ reason: "WRONG_FILE", details: "", state: "idle" });
  const pollRef = useRef(null);

  const loadListing = () => getListing(post.id).then(setListing).catch(() => setListing(null));
  useEffect(() => { loadListing(); }, [post.id]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!currentUser) return undefined;
    let cancelled = false;
    const check = () => getOwnership(post.id).catch(() => null);
    check().then((o) => { if (!cancelled && o) setOwned(o); });

    // Back from Stripe Checkout
    const params = new URLSearchParams(window.location.search);
    const result = params.get("purchase");
    const tier = params.get("tier");
    if (result) {
      params.delete("purchase");
      params.delete("tier");
      const rest = params.toString();
      window.history.replaceState(window.history.state, "", window.location.pathname + (rest ? `?${rest}` : ""));
    }
    if (result === "canceled") {
      setNotice("canceled");
      if (tier === "EXCLUSIVE") releaseCheckout(post.id).then(loadListing).catch(() => {});
    }
    if (result === "success") {
      setNotice("confirming");
      const started = Date.now();
      pollRef.current = setInterval(async () => {
        const o = await check();
        if (cancelled) return;
        if (o && (tier ? o.tiers.includes(tier) : o.tiers.length > 0)) {
          setOwned(o);
          setNotice("confirmed");
          loadListing();
          clearInterval(pollRef.current);
        } else if (Date.now() - started > 30000) {
          setNotice("slow");
          clearInterval(pollRef.current);
        }
      }, 2000);
    }
    return () => { cancelled = true; clearInterval(pollRef.current); };
  }, [post.id, currentUser]); // eslint-disable-line react-hooks/exhaustive-deps

  const tiers = listing?.tiers || [];
  const highestOwned = Math.max(-1, ...owned.tiers.map((t) => TIER_ORDER.indexOf(t)));
  const buyable = tiers.filter((t) => TIER_ORDER.indexOf(t.tier) > highestOwned
    && !(t.tier === "EXCLUSIVE" && listing?.exclusiveOnHold));
  const choice = tiers.find((t) => t.tier === selected) || buyable[0] || null;
  const ownedNames = owned.tiers.map((t) => tiers.find((x) => x.tier === t)?.name || t);
  const soldOut = listing?.saleStatus === "SOLD_EXCLUSIVE";

  const buy = async () => {
    if (!currentUser) {
      navigate("/login", { state: { from: { pathname: `/post/${post.id}` } } });
      return;
    }
    if (!choice) return;
    setBusy("checkout");
    setError(null);
    try {
      window.location.href = await startCheckout(post.id, choice.tier);
    } catch (err) {
      setError(saleError(err, "Couldn't start checkout. Try again."));
      setBusy(null);
      loadListing();
    }
  };

  const download = async (file) => {
    setBusy(file);
    setError(null);
    try {
      await downloadPurchase(post.id, file);
    } catch (err) {
      setError(saleError(err, "Couldn't start the download. Try again."));
    } finally {
      setBusy(null);
    }
  };

  const sendReport = async (event) => {
    event.preventDefault();
    setReport((r) => ({ ...r, state: "sending" }));
    try {
      await reportPurchase(post.id, report.reason, report.details.trim());
      setReport((r) => ({ ...r, state: "sent" }));
    } catch (err) {
      setReport((r) => ({ ...r, state: "idle" }));
      setError(saleError(err, "Couldn't send the report. Try again."));
    }
  };

  if (!listing) return null;
  const hasFiles = isOwner || owned.files.length > 0;

  return (
    <section className="fm-buy" aria-label="Licences for this track">
      <header className="fm-buy__head">
        <h2 className="fm-buy__title">{soldOut ? "Sold exclusively" : isOwner ? "You're selling this" : "Licence this track"}</h2>
        <p className="fm-buy__count">
          <Icon name="tag" size={16} />
          {soldOut ? "This beat is no longer for sale." : timesBought(listing.salesCount)}
        </p>
      </header>

      {!soldOut && !isOwner && tiers.length > 0 && (
        <>
          <div className="fm-buy__tiers" role="radiogroup" aria-label="Choose a licence">
            {tiers.map((t) => {
              const rank = TIER_ORDER.indexOf(t.tier);
              const ownedIt = rank <= highestOwned;
              const held = t.tier === "EXCLUSIVE" && listing.exclusiveOnHold;
              const disabled = ownedIt || held;
              const isChoice = !disabled && choice?.tier === t.tier;
              return (
                <div key={t.tier} className={`fm-buy__tier${isChoice ? " is-selected" : ""}${disabled ? " is-disabled" : ""}`}>
                  <label className="fm-buy__tier-main">
                    <input
                      type="radio"
                      name={`fm-buy-${post.id}`}
                      value={t.tier}
                      checked={isChoice}
                      disabled={disabled}
                      onChange={() => setSelected(t.tier)}
                    />
                    <span className="fm-buy__tier-text">
                      <span className="fm-buy__tier-name">{t.name}</span>
                      <span className="fm-buy__muted">
                        {ownedIt ? "Included in what you own" : held ? "Someone's checking this out. Try again in a few minutes." : t.files.map((f) => FILE_LABELS[f]).join(" + ")}
                      </span>
                    </span>
                    <strong className="fm-buy__tier-price">{formatCents(t.priceCents)}</strong>
                  </label>
                  <button
                    type="button"
                    className="fm-link-btn fm-buy__terms-toggle"
                    aria-expanded={openTerms === t.tier}
                    onClick={() => setOpenTerms(openTerms === t.tier ? null : t.tier)}
                  >
                    {openTerms === t.tier ? "Hide terms" : "What you can do"}
                  </button>
                  {openTerms === t.tier && (
                    <ul className="fm-buy__terms">
                      {t.terms.map((term) => <li key={term}>{term}</li>)}
                    </ul>
                  )}
                </div>
              );
            })}
          </div>

          {choice && (
            <div className="fm-buy__action">
              <button type="button" className="fm-btn fm-btn--primary" onClick={buy} disabled={busy === "checkout" || notice === "confirming"}>
                <Icon name="bag" size={18} />
                {busy === "checkout"
                  ? "Opening checkout…"
                  : currentUser ? `Buy ${choice.name} · ${formatCents(choice.totalCents)}` : "Log in to buy"}
              </button>
              <p className="fm-buy__note">
                {choice.tier === "EXCLUSIVE"
                  ? "You'll be the only buyer from now on. Leases sold before stay valid."
                  : "Non-exclusive: other artists can license this too."}
                {" "}Includes a {formatCents(choice.serviceFeeCents)} service fee for card processing. Secure checkout by Stripe.
              </p>
              <p className="fm-buy__note">
                By buying, you agree to the {choice.name} terms and the <a href="/buyer-terms" target="_blank" rel="noopener">buyer terms and refund policy</a>.
              </p>
            </div>
          )}
        </>
      )}

      {hasFiles && (
        <div className="fm-buy__owned">
          <p className="fm-buy__muted">
            {isOwner ? "Your files:" : `You own the ${ownedNames.join(" and ")}. Your files:`}
          </p>
          <div className="fm-buy__files">
            {owned.files.map((file) => (
              <button key={file} type="button" className="fm-btn fm-btn--secondary" onClick={() => download(file)} disabled={busy === file}>
                <Icon name="download" size={18} />
                {busy === file ? "Starting…" : FILE_LABELS[file] || file}
              </button>
            ))}
          </div>
          {!isOwner && (
            <p className="fm-buy__muted">
              Your licence PDF is in <a href="/purchases">Purchases</a>.{" "}
              {!reporting && report.state !== "sent" && (
                <button type="button" className="fm-link-btn" onClick={() => setReporting(true)}>Not what was advertised?</button>
              )}
            </p>
          )}
        </div>
      )}

      {reporting && report.state !== "sent" && (
        <form className="fm-buy__report" onSubmit={sendReport}>
          <label className="fm-field__label" htmlFor={`fm-report-${post.id}`}>What&apos;s wrong?</label>
          <select
            id={`fm-report-${post.id}`}
            className="fm-input"
            value={report.reason}
            onChange={(e) => setReport((r) => ({ ...r, reason: e.target.value }))}
          >
            {REPORT_REASONS.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
          </select>
          <textarea
            className="fm-input"
            rows={3}
            maxLength={2000}
            placeholder="Tell us more (optional)"
            aria-label="Details"
            value={report.details}
            onChange={(e) => setReport((r) => ({ ...r, details: e.target.value }))}
          />
          <div className="fm-buy__files">
            <button type="submit" className="fm-btn fm-btn--secondary" disabled={report.state === "sending"}>
              {report.state === "sending" ? "Sending…" : "Send report"}
            </button>
            <button type="button" className="fm-link-btn" onClick={() => setReporting(false)}>Cancel</button>
          </div>
        </form>
      )}
      {report.state === "sent" && (
        <p className="fm-buy__note" role="status">Thanks. We&apos;ll look into it and refund you if the files aren&apos;t as advertised.</p>
      )}

      {notice === "confirming" && <p className="fm-buy__note" role="status">Payment received. Confirming your purchase…</p>}
      {notice === "confirmed" && <p className="fm-buy__note" role="status">Thanks for your purchase! Your files are above, and your licence is in <a href="/purchases">Purchases</a>.</p>}
      {notice === "slow" && <p className="fm-buy__note" role="status">This is taking longer than usual. Your purchase will show up in <a href="/purchases">Purchases</a> shortly.</p>}
      {notice === "canceled" && <p className="fm-buy__note" role="status">Checkout canceled. You weren&apos;t charged.</p>}
      {error && <p className="fm-field__error fm-buy__note" role="alert">{error}</p>}
    </section>
  );
}

export default BuyBox;
