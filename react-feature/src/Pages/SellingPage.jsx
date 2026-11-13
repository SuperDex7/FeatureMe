import { useEffect, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import Icon from "../Components/ui/Icon";
import { formatCents, getPayoutDashboard, getSellerStatus, saleError, startPayoutSetup } from "../services/SalesService";
import "../Styling/SalesPages.css";

const STEPS = [
  { title: "Set up payouts", text: "Stripe asks for your details and bank account. It takes a few minutes, and FeatureMe never sees your bank details." },
  { title: "Choose Sell it on a post", text: "Set your price and add the file buyers get, like the untagged WAV or stems." },
  { title: "Get paid", text: "Each sale goes straight to your Stripe account, and Stripe pays it out to your bank." },
];

function SellingPage() {
  const [status, setStatus] = useState(null);
  const [state, setState] = useState("loading"); // loading | ready | error
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const params = new URLSearchParams(window.location.search);
  const returned = params.has("done");
  const expired = params.has("refresh");

  const load = () => {
    setState("loading");
    getSellerStatus()
      .then((data) => { setStatus(data); setState("ready"); })
      .catch(() => setState("error"));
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
            <p className="fm-sales__subtitle">Sell downloads of your beats and tracks. You set the price and keep {100 - fee}% of it.</p>
          </header>

          {state === "loading" && <div className="fm-card fm-sales__card"><p className="fm-sales__muted">{expired ? "Opening Stripe…" : "Loading…"}</p></div>}

          {state === "error" && (
            <div className="fm-card fm-sales__card" role="alert">
              <p>Couldn&apos;t load your payout setup.</p>
              <button type="button" className="fm-btn fm-btn--secondary" onClick={load}>Try again</button>
            </div>
          )}

          {state === "ready" && status && (
            <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-payouts">
              <h2 id="fm-sales-payouts" className="fm-sales__card-title"><Icon name="wallet" />Payouts</h2>
              {status.ready ? (
                <>
                  <p className="fm-sales__status fm-sales__status--ok"><Icon name="check" size={18} strokeWidth={2.4} />You can sell posts.</p>
                  {!status.payoutsEnabled && (
                    <p className="fm-sales__muted">Stripe still needs a few details before it can pay out to your bank. Sales are held for you until then.</p>
                  )}
                  <div className="fm-sales__stats">
                    <div><strong>{status.sales}</strong><span>{status.sales === 1 ? "sale" : "sales"}</span></div>
                    <div><strong>{formatCents(status.earnedCents)}</strong><span>earned</span></div>
                  </div>
                  <div className="fm-sales__actions">
                    <a href="/create-post" className="fm-btn fm-btn--primary">Sell a new post</a>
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
                    <button type="button" className="fm-btn fm-btn--primary" onClick={() => openStripe(startPayoutSetup)} disabled={busy}>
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

          <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-how">
            <h2 id="fm-sales-how" className="fm-sales__card-title">How it works</h2>
            <ol className="fm-sales__steps">
              {STEPS.map((step) => (
                <li key={step.title}><strong>{step.title}</strong><span>{step.text}</span></li>
              ))}
            </ol>
            <p className="fm-sales__muted">
              On a {formatCents(1000)} sale you get {formatCents(1000 - (1000 * fee) / 100)}. Buyers pay a small service fee on top that covers card processing, so it never comes out of your share.
            </p>
          </section>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default SellingPage;
