// Profile pictures by username, for places that only know names (chat members).
// Each person is looked up once per app session.
import { useEffect, useState } from 'react';
import { getUser } from '../services/content';

const cache = new Map(); // userName -> Promise<string | null>

export function profilePicOf(userName) {
  if (!userName) return Promise.resolve(null);
  if (!cache.has(userName)) {
    const lookup = getUser(userName)
      .then((u) => u?.profilePic || null)
      .catch(() => {
        cache.delete(userName); // try again next time
        return null;
      });
    cache.set(userName, lookup);
  }
  return cache.get(userName);
}

/** { [userName]: picture url or null } for the names given; fills in as they load */
export default function useProfilePics(names) {
  const key = [...new Set((names || []).filter(Boolean))].sort().join('\n');
  const [pics, setPics] = useState({});
  useEffect(() => {
    let alive = true;
    const list = key ? key.split('\n') : [];
    Promise.all(list.map((n) => profilePicOf(n).then((uri) => [n, uri]))).then((pairs) => {
      if (alive) setPics(Object.fromEntries(pairs));
    });
    return () => { alive = false; };
  }, [key]);
  return pics;
}
