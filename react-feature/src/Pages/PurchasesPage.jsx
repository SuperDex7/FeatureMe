import { useEffect, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import ReportPurchase from "../Components/ReportPurchase";
import Icon from "../Components/ui/Icon";
import { FILE_LABELS, downloadLicense, downloadPurchase, formatCents, getMyPurchases, saleError } from "../services/SalesService";
import "../Styling/SalesPages.css";

const PAGE_SIZE = 20;
const TIER_NAMES = { BASIC: "Basic lease", PREMIUM: "Premium lease", STEMS: "Stems lease", EXCLUSIVE: "Exclusive rights" };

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

  // key identifies the button that's busy
  const run = async (key, action) => {
    setDownloading(key);
    setError(null);
    try {
      await action();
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
            <p className="fm-sales__subtitle">Your licences and files. Download them again any time.</p>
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
                <li key={item.purchaseId} className="fm-card fm-sales__item fm-sales__item--purchase">
                  <span className="fm-sales__item-icon"><Icon name="music" /></span>
                  <span className="fm-sales__item-meta">
                    <a href={`/post/${item.postId}`} className="fm-sales__item-title">{item.title || "Untitled"}</a>
                    <span className="fm-sales__muted">
                      {TIER_NAMES[item.tier] || "Licence"} · by {item.sellerUserName} · {formatCents(item.priceCents)}
                      {item.purchasedAt && ` · ${new Date(item.purchasedAt).toLocaleDateString()}`}
                    </span>
                  </span>
                  {item.status === "DISPUTED" ? (
                    <span className="fm-sales__muted">On hold while a payment dispute is open</span>
                  ) : (
                    <span className="fm-sales__item-actions">
                      {(item.files || []).map((file) => (
                        <button
                          key={file}
                          type="button"
                          className="fm-btn fm-btn--secondary"
                          onClick={() => run(`${item.purchaseId}-${file}`, () => downloadPurchase(item.postId, file))}
                          disabled={downloading === `${item.purchaseId}-${file}`}
                        >
                          <Icon name="download" size={18} />
                          {downloading === `${item.purchaseId}-${file}` ? "Starting…" : FILE_LABELS[file] || file}
                        </button>
                      ))}
                      <button
                        type="button"
                        className="fm-btn fm-btn--secondary"
                        onClick={() => run(`${item.purchaseId}-license`, () => downloadLicense(item.purchaseId, item.title))}
                        disabled={downloading === `${item.purchaseId}-license`}
                      >
                        <Icon name="file" size={18} />
                        {downloading === `${item.purchaseId}-license` ? "Starting…" : "Licence"}
                      </button>
                    </span>
                  )}
                  {item.status !== "DISPUTED" && (
                    <div className="fm-sales__item-report"><ReportPurchase postId={item.postId} /></div>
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
