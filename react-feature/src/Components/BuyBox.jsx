import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import Icon from "./ui/Icon";
import { downloadPurchase, formatCents, getOwned, getQuote, saleError, startCheckout } from "../services/SalesService";
import "../Styling/SalesPages.css";

// Buy / download box for a post that's for sale. The purchase is recorded by
// Stripe's webhook, so coming back from checkout we wait for the server to
// confirm it rather than trusting the URL.
function BuyBox({ post, currentUser, isOwner }) {
  const navigate = useNavigate();
  const [quote, setQuote] = useState(null);
  const [owned, setOwned] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [notice, setNotice] = useState(null); // confirming | confirmed | slow | canceled
  const pollRef = useRef(null);

  useEffect(() => {
    getQuote(post.id).then(setQuote).catch(() => setQuote(null));
  }, [post.id]);

  useEffect(() => {
    if (!currentUser || isOwner) return undefined;
    let cancelled = false;
    const check = () => getOwned([post.id]).then((ids) => ids.includes(post.id)).catch(() => false);
    check().then((has) => { if (!cancelled) setOwned(has); });

    // Back from Stripe Checkout
    const params = new URLSearchParams(window.location.search);
    const result = params.get("purchase");
    if (result) {
      params.delete("purchase");
      const rest = params.toString();
      window.history.replaceState(window.history.state, "", window.location.pathname + (rest ? `?${rest}` : ""));
    }
    if (result === "canceled") setNotice("canceled");
    if (result === "success") {
      setNotice("confirming");
      const started = Date.now();
      pollRef.current = setInterval(async () => {
        const has = await check();
        if (cancelled) return;
        if (has) {
          setOwned(true);
          setNotice("confirmed");
          clearInterval(pollRef.current);
        } else if (Date.now() - started > 30000) {
          setNotice("slow");
          clearInterval(pollRef.current);
        }
      }, 2000);
    }
    return () => { cancelled = true; clearInterval(pollRef.current); };
  }, [post.id, currentUser, isOwner]);

  const buy = async () => {
    if (!currentUser) {
      navigate("/login", { state: { from: { pathname: `/post/${post.id}` } } });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      window.location.href = await startCheckout(post.id);
    } catch (err) {
      setError(saleError(err, "Couldn't start checkout. Try again."));
      setBusy(false);
    }
  };

  const download = async () => {
    setBusy(true);
    setError(null);
    try {
      await downloadPurchase(post.id);
    } catch (err) {
      setError(saleError(err, "Couldn't start the download. Try again."));
    } finally {
      setBusy(false);
    }
  };

  const price = formatCents(Math.round(post.price * 100));

  return (
    <section className="fm-buy" aria-label="Buy this track">
      <div className="fm-buy__price">
        <strong>{price}</strong>
        <span>
          {isOwner
            ? "You're selling this. Buyers get the file you uploaded for sale."
            : owned
              ? "You own this."
              : quote
                ? `+ ${formatCents(quote.serviceFeeCents)} service fee`
                : "Download to keep"}
        </span>
      </div>

      {isOwner || owned ? (
        <button type="button" className="fm-btn fm-btn--primary" onClick={download} disabled={busy}>
          <Icon name="download" size={18} />
          {busy ? "Starting…" : isOwner ? "Download your file" : "Download"}
        </button>
      ) : (
        <button type="button" className="fm-btn fm-btn--primary" onClick={buy} disabled={busy || notice === "confirming"}>
          <Icon name="bag" size={18} />
          {busy ? "Opening checkout…" : currentUser ? `Buy for ${quote ? formatCents(quote.totalCents) : price}` : "Log in to buy"}
        </button>
      )}

      {notice === "confirming" && <p className="fm-buy__note" role="status">Payment received. Confirming your purchase…</p>}
      {notice === "confirmed" && <p className="fm-buy__note" role="status">Thanks for your purchase! It&apos;s also saved in <a href="/purchases">Purchases</a>.</p>}
      {notice === "slow" && <p className="fm-buy__note" role="status">This is taking longer than usual. Your purchase will show up in <a href="/purchases">Purchases</a> shortly.</p>}
      {notice === "canceled" && <p className="fm-buy__note" role="status">Checkout canceled. You weren&apos;t charged.</p>}
      {error && <p className="fm-field__error fm-buy__note" role="alert">{error}</p>}
      {!isOwner && !owned && !notice && (
        <p className="fm-buy__note">Secure checkout by Stripe. The service fee covers card processing.</p>
      )}
    </section>
  );
}

export default BuyBox;
