import { useEffect, useId, useState } from 'react';
import Icon from './Icon';
import api from '../../services/AuthService';
import { isBlocked } from '../../services/blocks';

const DEFAULT_AVATAR = '/dpp.jpg';

const showDefaultAvatar = (event) => {
  if (!event.currentTarget.src.endsWith(DEFAULT_AVATAR)) event.currentTarget.src = DEFAULT_AVATAR;
};

// People you've blocked are left out (you can't feature or message them)
const searchArtists = (q) => api.get(`/user/get/search/${encodeURIComponent(q)}?page=0&size=20`)
  .then(({ data }) => (data.content || []).filter((user) => !isBlocked(user.userName)));

// Search artists by username and pick them. With `selected`, results toggle
// (checkmark when picked); without it, each result shows `actionLabel` and
// calls onPick once. Styles: .fm-search-field, .fm-people, .fm-person in components.css.
//
// Optional: `search` (q => Promise of users) to search somewhere else,
// `detail` (user => text) for the line under the name (default: their bio),
// `placeholder`, and `refreshKey` (change it to run the search again).
function UserPicker({
  label, exclude = [], selected, onPick, actionLabel,
  search = searchArtists, detail = (user) => user.bio, placeholder = 'Search by username', refreshKey,
}) {
  const inputId = useId();
  const [term, setTerm] = useState('');
  const [results, setResults] = useState([]);
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    const q = term.trim();
    if (!q) {
      setResults([]);
      setSearching(false);
      return undefined;
    }
    let cancelled = false;
    setSearching(true);
    const timer = setTimeout(async () => {
      try {
        const found = await search(q);
        if (!cancelled) setResults(found);
      } catch (err) {
        console.error('Error searching users:', err);
        if (!cancelled) setResults([]);
      } finally {
        if (!cancelled) setSearching(false);
      }
    }, 300);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps -- search is a prop; re-run on term or refreshKey
  }, [term, refreshKey]);

  const visible = results.filter((user) => !exclude.includes(user.userName));

  return (
    <div className="fm-field">
      <label className="fm-field__label" htmlFor={inputId}>{label}</label>
      <div className="fm-search-field">
        <Icon name="search" size={18} />
        <input
          id={inputId}
          type="search"
          className="fm-input"
          placeholder={placeholder}
          value={term}
          onChange={(e) => setTerm(e.target.value)}
          autoComplete="off"
          data-autofocus
        />
        {searching && <span className="fm-mini-spinner fm-search-field__spinner" aria-label="Searching" />}
      </div>
      {term.trim() && !searching && visible.length === 0 && (
        <p className="fm-field__hint">Nobody found for &ldquo;{term.trim()}&rdquo;.</p>
      )}
      {visible.length > 0 && (
        <ul className="fm-people">
          {visible.map((user) => {
            const isSelected = selected?.includes(user.userName);
            const line = detail(user);
            return (
              <li key={user.id || user.userName}>
                <button
                  type="button"
                  className={`fm-person${isSelected ? ' is-selected' : ''}`}
                  onClick={() => onPick(user)}
                  aria-pressed={selected ? isSelected : undefined}
                >
                  <img src={user.profilePic || DEFAULT_AVATAR} alt="" onError={showDefaultAvatar} />
                  <span className="fm-person__text">
                    <span className="fm-person__name">{user.userName}</span>
                    {line && <span className="fm-person__bio">{line}</span>}
                  </span>
                  <span className="fm-person__action" aria-hidden="true">
                    {selected
                      ? (isSelected ? <Icon name="check" size={18} strokeWidth={2.4} /> : <Icon name="plus" size={18} />)
                      : actionLabel}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

export default UserPicker;
