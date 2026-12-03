import { useEffect, useId, useState } from "react";
import Icon from "../ui/Icon";
import {
  banUser, deletePost, endTimeout, findPost, getActions, getUser, holdPost, releasePost, searchUsers, timeOutUser, unbanUser,
} from "../../services/AdminService";
import { saleError } from "../../services/SalesService";

const TIMEOUT_LENGTHS = [
  { value: "HOUR", label: "1 hour" },
  { value: "DAY", label: "24 hours" },
  { value: "WEEK", label: "7 days" },
  { value: "MONTH", label: "30 days" },
];
const LENGTH_LABELS = Object.fromEntries(TIMEOUT_LENGTHS.map((l) => [l.value, l.label]));

const STATUS_LABELS = { ACTIVE: "Active", TIMED_OUT: "Timed out", BANNED: "Banned" };
const ACTION_LABELS = {
  TIMEOUT: "timed out",
  TIMEOUT_ENDED: "ended the timeout of",
  BAN: "banned",
  UNBAN: "unbanned",
  HOLD_POST: "took off sale",
  RELEASE_POST: "put back on sale",
  DELETE_POST: "deleted",
  DELETE_COMMENT: "deleted a comment by",
  REMOVE_PICTURE: "removed the profile picture of",
  REMOVE_BANNER: "removed the banner of",
};

const when = (iso) => (iso ? new Date(iso).toLocaleString(undefined, { month: "short", day: "numeric", year: "numeric", hour: "numeric", minute: "2-digit" }) : "");
const day = (iso) => (iso ? new Date(iso).toLocaleDateString(undefined, { month: "short", day: "numeric", year: "numeric" }) : "");

function History({ items }) {
  if (!items?.length) return null;
  return (
    <ul className="fm-admin__history">
      {items.map((a) => (
        <li key={a.id} className="fm-sales__muted">
          {when(a.at)} · @{a.byUserName} {ACTION_LABELS[a.action] || a.action}
          {a.detail && ` (${a.detail})`}
          {a.reason && <>: <span className="fm-admin__note">{a.reason}</span></>}
        </li>
      ))}
    </ul>
  );
}

/** Says what just happened, with Undo when it can be undone */
function Done({ done }) {
  if (!done) return null;
  return (
    <p className="fm-admin__done" role="status">
      <Icon name="check" size={16} /> {done.text}
      {done.undo && (
        <button type="button" className="fm-link-btn" onClick={done.undo} disabled={done.busy}>
          {done.busy ? "Undoing…" : "Undo"}
        </button>
      )}
    </p>
  );
}

// ---- People ----------------------------------------------------------------

function PersonCard({ person, onChanged }) {
  const ids = useId();
  const [reason, setReason] = useState("");
  const [length, setLength] = useState("DAY");
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);
  const [confirmBan, setConfirmBan] = useState(false);
  const [done, setDone] = useState(null);

  const act = async (key, call, describe, undo) => {
    setBusy(key);
    setError(null);
    try {
      const updated = await call();
      onChanged(updated);
      setReason("");
      setConfirmBan(false);
      setDone(describe ? { text: describe(updated), undo } : null);
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
    } finally {
      setBusy(null);
    }
  };

  const undoWith = (call, text) => async () => {
    setDone((d) => ({ ...d, busy: true }));
    try {
      onChanged(await call());
      setDone({ text });
    } catch (err) {
      setDone(null);
      setError(saleError(err, "Couldn't undo. Try again."));
    }
  };

  const name = `@${person.userName}`;
  return (
    <div className="fm-admin__person">
      <div className="fm-admin__report-head">
        <span className="fm-sales__item-meta">
          <a href={`/profile/${person.userName}`} className="fm-sales__item-title">{name}</a>
          <span className="fm-sales__muted">{person.email} · joined {day(person.joined)}</span>
        </span>
        <span className={`fm-pill${person.status === "ACTIVE" ? "" : " fm-admin__pill--warn"}`}>{STATUS_LABELS[person.status]}</span>
      </div>
      <p className="fm-sales__muted">
        {person.followers} followers · {person.posts} posts · {person.listedPosts} for sale · {person.sales} sales · {person.purchases} purchases
        {person.role === "USERPLUS" && " · Plus"}
      </p>

      {person.status === "TIMED_OUT" && (
        <p>Timed out until <strong>{when(person.timedOutUntil)}</strong>{person.timeoutReason && `: ${person.timeoutReason}`}</p>
      )}
      {person.status === "BANNED" && (
        <p>Banned {person.bannedAt && `on ${day(person.bannedAt)}`}{person.banReason && `: ${person.banReason}`}</p>
      )}

      {person.admin ? (
        <p className="fm-sales__muted">Admin: can&apos;t be timed out or banned here.</p>
      ) : (
        <div className="fm-admin__close">
          {person.status !== "BANNED" && (
            <input
              className="fm-input"
              maxLength={500}
              placeholder="Reason (optional, only admins see it)"
              aria-label={`Reason for ${name}`}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          )}
          <div className="fm-sales__actions">
            {person.status === "ACTIVE" && (
              <>
                <label className="fm-visually-hidden" htmlFor={`${ids}-len`}>Timeout length</label>
                <select id={`${ids}-len`} className="fm-input fm-admin__select" value={length} onChange={(e) => setLength(e.target.value)}>
                  {TIMEOUT_LENGTHS.map((l) => <option key={l.value} value={l.value}>{l.label}</option>)}
                </select>
                <button
                  type="button"
                  className="fm-btn fm-btn--secondary"
                  disabled={busy !== null}
                  onClick={() => act("timeout", () => timeOutUser(person.id, length, reason.trim()),
                    () => `Timed out ${name} for ${LENGTH_LABELS[length]}.`,
                    undoWith(() => endTimeout(person.id), `Timeout ended for ${name}.`))}
                >
                  {busy === "timeout" ? "Saving…" : "Time out"}
                </button>
              </>
            )}
            {person.status === "TIMED_OUT" && (
              <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null}
                onClick={() => act("end", () => endTimeout(person.id), () => `Timeout ended for ${name}.`)}>
                {busy === "end" ? "Saving…" : "End timeout"}
              </button>
            )}
            {person.status === "BANNED" ? (
              <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null}
                onClick={() => act("unban", () => unbanUser(person.id), () => `Unbanned ${name}. Posts the ban took off sale are back on sale.`)}>
                {busy === "unban" ? "Saving…" : "Unban"}
              </button>
            ) : !confirmBan && (
              <button type="button" className="fm-btn fm-btn--danger" disabled={busy !== null} onClick={() => setConfirmBan(true)}>Ban</button>
            )}
          </div>
          {confirmBan && (
            <div className="fm-admin__confirm" role="group" aria-label={`Confirm banning ${name}`}>
              <p>Ban {name}? They&apos;re logged out everywhere and can&apos;t log back in, and their {person.listedPosts} posts for sale come off sale. You can undo this.</p>
              <div className="fm-sales__actions">
                <button type="button" className="fm-btn fm-btn--danger" disabled={busy !== null}
                  onClick={() => act("ban", () => banUser(person.id, reason.trim()), () => `Banned ${name}.`,
                    undoWith(() => unbanUser(person.id), `Unbanned ${name}.`))}>
                  {busy === "ban" ? "Banning…" : `Yes, ban ${name}`}
                </button>
                <button type="button" className="fm-btn fm-btn--secondary" onClick={() => setConfirmBan(false)}>Cancel</button>
              </div>
            </div>
          )}
        </div>
      )}
      <Done done={done} />
      {error && <p className="fm-field__error" role="alert">{error}</p>}
      <History items={person.history} />
    </div>
  );
}

function PeopleTool({ onAction }) {
  const id = useId();
  const [q, setQ] = useState("");
  const [results, setResults] = useState(null);
  const [person, setPerson] = useState(null);
  const [state, setState] = useState("idle"); // idle | loading | error
  const [error, setError] = useState(null);

  const search = async (event) => {
    event.preventDefault();
    if (q.trim().length < 2) return;
    setState("loading");
    setError(null);
    setPerson(null);
    try {
      setResults(await searchUsers(q.trim()));
      setState("idle");
    } catch (err) {
      setError(saleError(err, "Couldn't search. Try again."));
      setState("error");
    }
  };

  const open = async (userId) => {
    setError(null);
    try {
      setPerson(await getUser(userId));
    } catch (err) {
      setError(saleError(err, "Couldn't open that account."));
    }
  };

  const changed = (updated) => {
    setPerson(updated);
    setResults((prev) => prev?.map((r) => (r.id === updated.id ? { ...r, status: updated.status } : r)));
    onAction();
  };

  return (
    <div className="fm-admin__tool">
      <h3 className="fm-admin__subhead">People</h3>
      <form className="fm-admin__search" onSubmit={search}>
        <label className="fm-visually-hidden" htmlFor={id}>User name or email</label>
        <input id={id} className="fm-input" placeholder="User name or email" value={q} onChange={(e) => setQ(e.target.value)} />
        <button type="submit" className="fm-btn fm-btn--secondary" disabled={state === "loading"}>
          <Icon name="search" size={18} />{state === "loading" ? "Finding…" : "Find"}
        </button>
      </form>
      {error && <p className="fm-field__error" role="alert">{error}</p>}
      {results && !person && (
        results.length === 0 ? <p className="fm-sales__muted">Nobody found.</p> : (
          <ul className="fm-sales__list">
            {results.map((r) => (
              <li key={r.id} className="fm-sales__item">
                <span className="fm-sales__item-meta">
                  <span className="fm-sales__item-title">@{r.userName}</span>
                  <span className="fm-sales__muted">{r.email}{r.status !== "ACTIVE" && ` · ${STATUS_LABELS[r.status]}`}</span>
                </span>
                <button type="button" className="fm-btn fm-btn--secondary" onClick={() => open(r.id)} aria-label={`Open @${r.userName}`}>Open</button>
              </li>
            ))}
          </ul>
        )
      )}
      {person && (
        <>
          {results?.length > 1 && <button type="button" className="fm-link-btn" onClick={() => setPerson(null)}>Back to results</button>}
          <PersonCard key={person.id} person={person} onChanged={changed} />
        </>
      )}
    </div>
  );
}

// ---- Posts -----------------------------------------------------------------

function saleLabel(post) {
  switch (post.saleStatus) {
    case "FOR_SALE": return "For sale";
    case "OFF_SALE": return "Off sale (by the seller)";
    case "SOLD_EXCLUSIVE": return "Sold exclusively";
    case "HELD": return post.heldBy === "BAN" ? "Off sale: its author is banned" : "Taken off sale by FeatureMe";
    default: return "Not for sale";
  }
}

function PostTool({ onAction }) {
  const id = useId();
  const [ref, setRef] = useState("");
  const [post, setPost] = useState(null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [done, setDone] = useState(null);

  const find = async (event) => {
    event.preventDefault();
    if (!ref.trim()) return;
    setBusy("find");
    setError(null);
    setDone(null);
    setConfirmDelete(false);
    try {
      setPost(await findPost(ref.trim()));
    } catch (err) {
      setPost(null);
      setError(saleError(err, "Couldn't find that post."));
    } finally {
      setBusy(null);
    }
  };

  const act = async (key, call, after) => {
    setBusy(key);
    setError(null);
    try {
      const result = await call();
      after(result);
      setReason("");
      onAction();
    } catch (err) {
      setError(saleError(err, "That didn't work. Try again."));
    } finally {
      setBusy(null);
    }
  };

  const title = post ? `"${post.title || "Untitled"}"` : "";
  const undoHold = async () => {
    setDone((d) => ({ ...d, busy: true }));
    try {
      setPost(await releasePost(post.id));
      setDone({ text: `${title} is back on sale.` });
      onAction();
    } catch (err) {
      setDone(null);
      setError(saleError(err, "Couldn't undo. Try again."));
    }
  };

  return (
    <div className="fm-admin__tool">
      <h3 className="fm-admin__subhead">Posts</h3>
      <form className="fm-admin__search" onSubmit={find}>
        <label className="fm-visually-hidden" htmlFor={id}>Post link or id</label>
        <input id={id} className="fm-input" placeholder="Paste a post link or id" value={ref} onChange={(e) => setRef(e.target.value)} />
        <button type="submit" className="fm-btn fm-btn--secondary" disabled={busy === "find"}>
          <Icon name="search" size={18} />{busy === "find" ? "Finding…" : "Find"}
        </button>
      </form>
      {post && (
        <div className="fm-admin__person">
          <span className="fm-sales__item-meta">
            <a href={`/post/${post.id}`} className="fm-sales__item-title">{post.title || "Untitled"}</a>
            <span className="fm-sales__muted">
              by @{post.authorUserName} · posted {day(post.postedAt)} · {saleLabel(post)}
              {post.salesCount > 0 && ` · ${post.salesCount} sold`}
            </span>
          </span>
          <input
            className="fm-input"
            maxLength={500}
            placeholder="Reason (optional, only admins see it)"
            aria-label="Reason"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
          <div className="fm-sales__actions">
            {post.saleStatus === "FOR_SALE" && (
              <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null}
                onClick={() => act("hold", () => holdPost(post.id, reason.trim()), (p) => {
                  setPost(p);
                  setDone({ text: `${title} is off sale. The seller can't put it back.`, undo: undoHold });
                })}>
                {busy === "hold" ? "Saving…" : "Take off sale"}
              </button>
            )}
            {post.saleStatus === "HELD" && post.heldBy === "ADMIN" && (
              <button type="button" className="fm-btn fm-btn--secondary" disabled={busy !== null}
                onClick={() => act("release", () => releasePost(post.id), (p) => { setPost(p); setDone({ text: `${title} is back on sale.` }); })}>
                {busy === "release" ? "Saving…" : "Put back on sale"}
              </button>
            )}
            {!confirmDelete && (
              <button type="button" className="fm-btn fm-btn--danger" disabled={busy !== null} onClick={() => setConfirmDelete(true)}>Delete post</button>
            )}
          </div>
          {confirmDelete && (
            <div className="fm-admin__confirm" role="group" aria-label="Confirm deleting the post">
              <p>Delete {title} for good? This can&apos;t be undone. Its likes, comments and unsold files go; buyers keep their files and licences.</p>
              <div className="fm-sales__actions">
                <button type="button" className="fm-btn fm-btn--danger" disabled={busy !== null}
                  onClick={() => act("delete", () => deletePost(post.id, reason.trim()), () => {
                    setDone({ text: `Deleted ${title}.` });
                    setPost(null);
                    setConfirmDelete(false);
                  })}>
                  {busy === "delete" ? "Deleting…" : "Yes, delete it"}
                </button>
                <button type="button" className="fm-btn fm-btn--secondary" onClick={() => setConfirmDelete(false)}>Cancel</button>
              </div>
            </div>
          )}
          <History items={post.history} />
        </div>
      )}
      <Done done={done} />
      {error && <p className="fm-field__error" role="alert">{error}</p>}
    </div>
  );
}

// ---- Log -------------------------------------------------------------------

function ActionLog({ version }) {
  const [items, setItems] = useState(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    getActions().then((data) => { setItems(data); setFailed(false); }).catch(() => setFailed(true));
  }, [version]);

  return (
    <div className="fm-admin__tool">
      <h3 className="fm-admin__subhead">Recent admin actions</h3>
      {failed && <p className="fm-sales__muted">Couldn&apos;t load the log.</p>}
      {items && items.length === 0 && <p className="fm-sales__muted">Nothing yet.</p>}
      {items && items.length > 0 && (
        <ul className="fm-admin__history">
          {items.map((a) => (
            <li key={a.id}>
              <span className="fm-sales__muted">{when(a.at)} · </span>
              @{a.byUserName} {ACTION_LABELS[a.action] || a.action}{" "}
              {a.targetType === "USER" ? `@${a.targetName}`
                : a.targetType === "COMMENT" ? a.targetName
                  : <a href={`/post/${a.targetId}`}>{a.targetName || "a post"}</a>}
              {a.detail && <span className="fm-sales__muted"> ({a.detail})</span>}
              {a.reason && <span className="fm-sales__muted">: <span className="fm-admin__note">{a.reason}</span></span>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function AdminModeration() {
  const [version, setVersion] = useState(0);
  const bump = () => setVersion((v) => v + 1);
  return (
    <section className="fm-card fm-sales__card" aria-labelledby="fm-admin-moderation">
      <h2 id="fm-admin-moderation" className="fm-sales__card-title"><Icon name="user" />Moderation</h2>
      <p className="fm-sales__muted">
        Timed-out people can look around but can&apos;t post, comment, message, like, follow or buy. Banned people are logged out and can&apos;t log back in.
      </p>
      <PeopleTool onAction={bump} />
      <PostTool onAction={bump} />
      <ActionLog version={version} />
    </section>
  );
}

export default AdminModeration;
