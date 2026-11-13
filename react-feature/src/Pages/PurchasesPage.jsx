import { useEffect, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import Icon from "../Components/ui/Icon";
import { downloadPurchase, formatCents, getMyPurchases, saleError } from "../services/SalesService";
import "../Styling/SalesPages.css";

const PAGE_SIZE = 20;

function PurchasesPage() {
  const [items, setItems] = useState([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [state, setState] = useState("loading"); // loading | ready | error
  const [downloading, setDownloading] = useState(null);
  const [error, setError] = useState(null);

  const load = (nextPage) => {
    setState("loading");
    getMyPurchases(nextPage, PAGE_SIZE)
      .then((data) => {
        setItems((prev) => (nextPage === 0 ? data : [...prev, ...data]));
        setHasMore(data.length === PAGE_SIZE);
        setPage(nextPage);
        setState("ready");
      })
      .catch(() => setState("error"));
  };

  useEffect(() => { load(0); }, []);

  const download = async (postId) => {
    setDownloading(postId);
    setError(null);
    try {
      await downloadPurchase(postId);
    } catch (err) {
      setError(saleError(err, "Couldn't start the download. Try again."));
    } finally {
      setDownloading(null);
    }
  };

  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <div className="fm-sales">
          <header className="fm-sales__intro">
            <h1 className="fm-sales__title">Purchases</h1>
            <p className="fm-sales__subtitle">Everything you&apos;ve bought. Download it again any time.</p>
          </header>

          {error && <p className="fm-field__error" role="alert">{error}</p>}

          {state === "error" && items.length === 0 ? (
            <div className="fm-card fm-sales__card" role="alert">
              <p>Couldn&apos;t load your purchases.</p>
              <button type="button" className="fm-btn fm-btn--secondary" onClick={() => load(0)}>Try again</button>
            </div>
          ) : state === "ready" && items.length === 0 ? (
            <div className="fm-card fm-sales__card fm-sales__empty">
              <Icon name="bag" size={28} />
              <p>You haven&apos;t bought anything yet.</p>
              <a href="/feed" className="fm-btn fm-btn--secondary">Browse the feed</a>
            </div>
          ) : (
            <ul className="fm-sales__list">
              {items.map((item) => (
                <li key={`${item.postId}-${item.purchasedAt}`} className="fm-card fm-sales__item">
                  <span className="fm-sales__item-icon"><Icon name="music" /></span>
                  <span className="fm-sales__item-meta">
                    <a href={`/post/${item.postId}`} className="fm-sales__item-title">{item.title || "Untitled"}</a>
                    <span className="fm-sales__muted">
                      by {item.sellerUserName} · {formatCents(item.priceCents)}
                      {item.purchasedAt && ` · ${new Date(item.purchasedAt).toLocaleDateString()}`}
                    </span>
                  </span>
                  {item.status === "DISPUTED" ? (
                    <span className="fm-sales__muted">On hold while a payment dispute is open</span>
                  ) : (
                    <button type="button" className="fm-btn fm-btn--secondary" onClick={() => download(item.postId)} disabled={downloading === item.postId}>
                      <Icon name="download" size={18} />
                      {downloading === item.postId ? "Starting…" : "Download"}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}

          {state === "loading" && <p className="fm-sales__muted">Loading…</p>}
          {state === "ready" && hasMore && (
            <button type="button" className="fm-btn fm-btn--secondary fm-sales__more" onClick={() => load(page + 1)}>Show more</button>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default PurchasesPage;
