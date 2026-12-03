import { useEffect, useState } from "react";
import { getBlockedList, unblockUser } from "../services/blocks";

/** Your blocked accounts, with Unblock (Edit profile > Account) */
function BlockedAccounts() {
  const [names, setNames] = useState(null);
  const [busy, setBusy] = useState(null);

  useEffect(() => {
    getBlockedList().then(setNames).catch(() => setNames([]));
  }, []);

  const unblock = async (name) => {
    setBusy(name);
    try {
      await unblockUser(name);
      setNames((prev) => prev.filter((n) => n !== name));
    } finally {
      setBusy(null);
    }
  };

  return (
    <section className="fm-profile-edit__section">
      <h3>Blocked accounts</h3>
      {names === null ? <p className="fm-field__hint">Loading…</p> : names.length === 0 ? (
        <p className="fm-field__hint">You haven&apos;t blocked anyone.</p>
      ) : (
        <ul className="fm-blocked-list">
          {names.map((name) => (
            <li key={name}>
              <a href={`/profile/${name}`}>@{name}</a>
              <button type="button" className="fm-btn fm-btn--secondary" onClick={() => unblock(name)} disabled={busy === name}>
                {busy === name ? "Unblocking…" : "Unblock"}
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export default BlockedAccounts;
