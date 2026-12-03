import { useEffect, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import Icon from "../Components/ui/Icon";
import SellerListings from "../Components/SellerListings";
import SellerTerms from "../Components/SellerTerms";
import { downloadLicense, formatCents, getMySales, getPayoutDashboard, getSellerStatus, saleError, startPayoutSetup } from "../services/SalesService";
import "../Styling/SalesPages.css";

const STEPS = [
  { title: "Agree to the seller terms", text: "The short version: only sell music that's yours, with no uncleared samples." },
  { title: "Set up payouts", text: "Stripe asks for your details and bank account. It takes a few minutes, and FeatureMe never sees your bank details." },
  { title: "Choose Sell licences on a post", text: "Upload the full-quality WAV, add stems if you have them, and price each licence: Basic, Premium, Stems and Exclusive." },
  { title: "Get paid", text: "Your part of each sale is sent to your Stripe account after 7 days (45 for sales in the iPhone app), then paid out to your bank." },
];
const TIER_NAMES = { BASIC: "Basic lease", PREMIUM: "Premium lease", STEMS: "Stems lease", EXCLUSIVE: "Exclusive rights" };

function SellingPage() {
  const [status, setStatus] = useState(null);
  const [state, setState] = useState("loading"); // loading | ready | error
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [sales, setSales] = useState([]);
  const [licenseBusy, setLicenseBusy] = useState(null);
  const [licenseError, setLicenseError] = useState(null);

  const params = new URLSearchParams(window.location.search);
  const returned = params.has("done");
  const expired = params.has("refresh");

  const load = () => {
    setState("loading");
    getSellerStatus()
      .then((data) => {
        setStatus(data);
        setState("ready");
        if (data.connected) getMySales(0, 10).then(setSales).catch(() => setSales([]));
      })
      .catch(() => setState("error"));
  };

  // The licence agreement the buyer got, as a PDF (refunded or disputed ones are marked)
  const openLicense = async (sale) => {
    setLicenseBusy(sale.purchaseId);
    setLicenseError(null);
    try {
      await downloadLicense(sale.purchaseId, sale.title);
    } catch (err) {
      setLicenseError(saleError(err, "Couldn't download the licence. Try again."));
    } finally {
      setLicenseBusy(null);
    }
  };

  const openStripe = async (getUrl) => {
    setBusy(true);
    setError(null);
    try {
      window.location.href = await getUrl();
    } catch (err) {
      setError(saleError(err, "Couldn't open Stripe. Try again."));
      setBusy(false);
    }
  };

  useEffect(() => {
    // Stripe's sign-up link expired or was reused: get a fresh one straight away
    if (expired) {
      openStripe(startPayoutSetup);
      return;
    }
    load();
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  const fee = status?.platformFeePercent ?? 15;

  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <div className="fm-sales">
          <header className="fm-sales__intro">
            <h1 className="fm-sales__title">Selling</h1>
            <p className="fm-sales__subtitle">Sell licences for your beats and tracks. You set the prices and keep {100 - fee}% of each.</p>
          </header>

          {state === "loading" && <div className="fm-card fm-sales__card"><p className="fm-sales__muted">{expired ? "Opening Stripe…" : "Loading…"}</p></div>}

          {state === "error" && (
            <div className="fm-card fm-sales__card" role="alert">
              <p>Couldn&apos;t load your payout setup.</p>
              <button type="button" className="fm-btn fm-btn--secondary" onClick={load}>Try again</button>
            </div>
          )}

          {state === "ready" && status && !status.termsAccepted && (
            <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-terms">
              <h2 id="fm-sales-terms" className="fm-sales__card-title"><Icon name="check" />Seller terms</h2>
              <p className="fm-sales__muted">
                {status.ready ? "Read and agree to the current seller terms before you put anything else on sale." : "Read and agree to these first, then set up payouts."}
              </p>
              <SellerTerms onAccepted={() => setStatus((s) => ({ ...s, termsAccepted: true }))} />
            </section>
          )}

          {state === "ready" && status && (
            <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-payouts">
              <h2 id="fm-sales-payouts" className="fm-sales__card-title"><Icon name="wallet" />Payouts</h2>
              {status.ready ? (
                <>
                  <p className="fm-sales__status fm-sales__status--ok"><Icon name="check" size={18} strokeWidth={2.4} />{status.termsAccepted ? "You can sell posts." : "Payouts are set up."}</p>
                  {!status.payoutsEnabled && (
                    <p className="fm-sales__muted">Stripe still needs a few details before it can pay out to your bank. Sales are held for you until then.</p>
                  )}
                  <div className="fm-sales__stats">
                    <div><strong>{status.sales}</strong><span>{status.sales === 1 ? "sale" : "sales"}</span></div>
                    <div><strong>{formatCents(status.earnedCents)}</strong><span>earned</span></div>
                  </div>
                  <p className="fm-sales__muted">
                    Money from each sale is held for {status.payoutDelayDays ?? 7} days in case of a refund, then sent to your Stripe account. It&apos;s held longer while a payment dispute is open.
                  </p>
                  <div className="fm-sales__actions">
                    {status.termsAccepted && <a href="/create-post" className="fm-btn fm-btn--primary">Sell a new post</a>}
                    <button type="button" className="fm-btn fm-btn--secondary" onClick={() => openStripe(getPayoutDashboard)} disabled={busy}>
                      {busy ? "Opening Stripe…" : "Payouts and tax forms"}
                    </button>
                  </div>
                </>
              ) : (
                <>
                  <p className="fm-sales__status">
                    {status.connected
                      ? (returned && status.detailsSubmitted
                        ? "Thanks! Stripe is checking your details. This is usually quick. Refresh in a minute."
                        : "You've started setting up payouts. Finish with Stripe to start selling.")
                      : "Connect a payout account to start selling."}
                  </p>
                  <div className="fm-sales__actions">
                    <button type="button" className="fm-btn fm-btn--primary" onClick={() => openStripe(startPayoutSetup)} disabled={busy || !status.termsAccepted}>
                      {busy ? "Opening Stripe…" : status.connected ? "Continue with Stripe" : "Set up payouts"}
                    </button>
                    {status.connected && <button type="button" className="fm-btn fm-btn--secondary" onClick={load} disabled={busy}>Refresh</button>}
                  </div>
                  <p className="fm-sales__muted">Payouts are available to creators in the US for now.</p>
                </>
              )}
              {error && <p className="fm-field__error" role="alert">{error}</p>}
            </section>
          )}

          {state === "ready" && status?.connected && (
            <SellerListings minCents={status.minPriceCents} maxCents={status.maxPriceCents} />
          )}

          {sales.length > 0 && (
            <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-recent">
              <h2 id="fm-sales-recent" className="fm-sales__card-title"><Icon name="tag" />Recent sales</h2>
              <ul className="fm-sales__list">
                {sales.map((sale) => (
                  <li key={sale.purchaseId} className="fm-sales__item">
                    <span className="fm-sales__item-meta">
                      <a href={`/post/${sale.postId}`} className="fm-sales__item-title">{sale.title || "Untitled"}</a>
                      <span className="fm-sales__muted">
                        {TIER_NAMES[sale.tier] || "Licence"} · {sale.buyerUserName}
                        {sale.soldAt && ` · ${new Date(sale.soldAt).toLocaleDateString()}`}
                        {sale.status === "REFUNDED" && " · Refunded"}
                        {sale.status === "DISPUTED" && " · Disputed"}
                      </span>
                    </span>
                    <strong className={sale.status === "PAID" ? "" : "fm-sales__muted"}>{formatCents(sale.sellerCents)}</strong>
                    <button
                      type="button"
                      className="fm-btn fm-btn--secondary"
                      onClick={() => openLicense(sale)}
                      disabled={licenseBusy === sale.purchaseId}
                      aria-label={`Licence for ${sale.title || "Untitled"}, sold to ${sale.buyerUserName}`}
                    >
                      <Icon name="file" size={16} />
                      {licenseBusy === sale.purchaseId ? "Starting…" : "Licence"}
                    </button>
                  </li>
                ))}
              </ul>
              {licenseError && <p className="fm-field__error" role="alert">{licenseError}</p>}
            </section>
          )}

          <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-how">
            <h2 id="fm-sales-how" className="fm-sales__card-title">How it works</h2>
            <ol className="fm-sales__steps">
              {STEPS.map((step) => (
                <li key={step.title}><strong>{step.title}</strong><span>{step.text}</span></li>
              ))}
            </ol>
            <p className="fm-sales__muted">
              On a {formatCents(5000)} licence you get {formatCents(5000 - (5000 * fee) / 100)}. Buyers pay a small service fee on top, and it never comes out of your share. Every buyer gets a licence PDF with the terms.
            </p>
          </section>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default SellingPage;
