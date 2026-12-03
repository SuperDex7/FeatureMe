import { useEffect, useState } from "react";
import { formatCents, getMyListings, saleError, updateListing } from "../services/SalesService";
import Icon from "./ui/Icon";
import "../Styling/SalesPages.css";

const PAGE_SIZE = 20;
const TIERS = [
  { id: "BASIC", name: "Basic lease", defaultPrice: "25" },
  { id: "PREMIUM", name: "Premium lease", defaultPrice: "50", needs: ["hasWav"], needsText: "Needs a WAV upload" },
  { id: "STEMS", name: "Stems lease", defaultPrice: "100", needs: ["hasWav", "hasStems"], needsText: "Needs a WAV and stems" },
  { id: "EXCLUSIVE", name: "Exclusive rights", defaultPrice: "500" },
];

const lowest = (listing) => Math.min(...Object.values(listing.priceCents).filter((c) => c > 0));

function summary(listing) {
  const sold = listing.salesCount > 0 ? ` · ${listing.salesCount} sold` : "";
  if (listing.saleStatus === "SOLD_EXCLUSIVE") return `Sold exclusively${sold}`;
  if (listing.saleStatus === "OFF_SALE") return `Off sale${sold}`;
  if (listing.saleStatus === "HELD") return `Taken off sale by FeatureMe. Contact us if you think that's a mistake.${sold}`;
  const waiting = listing.waitingFor?.length ? ` · Waiting for ${listing.waitingFor.join(", ")} to accept or set up payouts` : "";
  return `From ${formatCents(lowest(listing))}${sold}${waiting}`;
}

// Which licences a post offers and for how much
function ListingForm({ listing, minCents, maxCents, onSaved, onCancel }) {
  const [tiers, setTiers] = useState(() => Object.fromEntries(TIERS.map((t) => {
    const cents = listing.priceCents[t.id];
    return [t.id, { on: cents > 0, price: cents > 0 ? String(cents / 100) : t.defaultPrice }];
  })));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const rows = TIERS.map((t) => {
    const cents = Math.round(Number(tiers[t.id].price) * 100);
    const blocked = t.needs?.some((n) => !listing[n]) ? t.needsText : null;
    return { ...t, ...tiers[t.id], cents, blocked, active: tiers[t.id].on && !blocked, valid: cents >= minCents && cents <= maxCents };
  });
  const active = rows.filter((t) => t.active);
  const set = (id, change) => {
    setError(null);
    setTiers((prev) => ({ ...prev, [id]: { ...prev[id], ...change } }));
  };

  const save = async (prices) => {
    setBusy(true);
    setError(null);
    try {
      await updateListing(listing.postId, prices);
      onSaved();
    } catch (err) {
      setError(saleError(err, "Couldn't save. Try again."));
      setBusy(false);
    }
  };

  const submit = (event) => {
    event.preventDefault();
    if (active.some((t) => !t.valid)) {
      setError(`Prices must be between ${formatCents(minCents)} and ${formatCents(maxCents)}.`);
      return;
    }
    save(Object.fromEntries(active.map((t) => [t.id, t.cents / 100])));
  };

  return (
    <form className="fm-listing-form" onSubmit={submit} noValidate>
      {rows.map((t) => (
        <div key={t.id} className="fm-listing-form__row">
          <label className="fm-listing-form__tier">
            <input type="checkbox" checked={t.active} disabled={Boolean(t.blocked)} onChange={(e) => set(t.id, { on: e.target.checked })} />
            <span>{t.name}{t.blocked && <span className="fm-sales__muted"> · {t.blocked}</span>}</span>
          </label>
          {t.active && (
            <span className="fm-listing-form__price">
              <span aria-hidden="true">$</span>
              <input
                className={`fm-input${t.valid ? "" : " has-error"}`}
                type="number"
                inputMode="decimal"
                step="0.01"
                aria-label={`${t.name} price (USD)`}
                value={t.price}
                onChange={(e) => set(t.id, { price: e.target.value })}
              />
            </span>
          )}
        </div>
      ))}
      <p className="fm-sales__muted">Licences you&apos;ve already sold don&apos;t change. Someone already checking out can still pay the old price, unless you take that licence off sale.</p>
      <div className="fm-sales__actions">
        <button type="submit" className="fm-btn fm-btn--primary" disabled={busy || active.length === 0}>{busy ? "Saving…" : "Save"}</button>
        {listing.saleStatus === "FOR_SALE" && (
          <button type="button" className="fm-btn fm-btn--secondary" disabled={busy} onClick={() => save({})}>Take off sale</button>
        )}
        <button type="button" className="fm-link-btn" onClick={onCancel}>Cancel</button>
      </div>
      {error && <p className="fm-field__error" role="alert">{error}</p>}
    </form>
  );
}

// The creator's posts for sale, with their prices (Selling page)
function SellerListings({ minCents, maxCents }) {
  const [items, setItems] = useState([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [editing, setEditing] = useState(null);
  const [failed, setFailed] = useState(false);

  const load = (next) => getMyListings(next, PAGE_SIZE)
    .then((data) => {
      setItems((prev) => (next === 0 ? data : [...prev, ...data]));
      setHasMore(data.length === PAGE_SIZE);
      setPage(next);
      setFailed(false);
    })
    .catch(() => setFailed(true));
  useEffect(() => { load(0); }, []);

  if (items.length === 0 && !failed) return null;
  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-sales-listings">
      <h2 id="fm-sales-listings" className="fm-sales__card-title"><Icon name="tag" />Your listings</h2>
      {failed && (
        <p role="alert">Couldn&apos;t load your listings. <button type="button" className="fm-link-btn" onClick={() => load(0)}>Try again</button></p>
      )}
      <ul className="fm-sales__list">
        {items.map((item) => (
          <li key={item.postId} className="fm-sales__item fm-sales__item--listing">
            <span className="fm-sales__item-meta">
              <a href={`/post/${item.postId}`} className="fm-sales__item-title">{item.title || "Untitled"}</a>
              <span className="fm-sales__muted">{summary(item)}</span>
            </span>
            {item.saleStatus !== "SOLD_EXCLUSIVE" && item.saleStatus !== "HELD" && editing !== item.postId && (
              <button type="button" className="fm-btn fm-btn--secondary" onClick={() => setEditing(item.postId)}>
                {item.saleStatus === "OFF_SALE" ? "Put on sale" : "Edit"}
              </button>
            )}
            {editing === item.postId && (
              <ListingForm
                listing={item}
                minCents={minCents}
                maxCents={maxCents}
                onSaved={() => { setEditing(null); load(0); }}
                onCancel={() => setEditing(null)}
              />
            )}
          </li>
        ))}
      </ul>
      {hasMore && <button type="button" className="fm-btn fm-btn--secondary fm-sales__more" onClick={() => load(page + 1)}>Show more</button>}
    </section>
  );
}

export default SellerListings;
