// A paged list with pull-to-refresh and load-more. fetchPage(page) -> { items, totalPages }.
import { useCallback, useEffect, useRef, useState } from 'react';
import { errorMessage } from '../services/api';

export default function usePaged(fetchPage, deps = [], { idOf = (x) => x.id, enabled = true } = {}) {
  const [items, setItems] = useState([]);
  const [status, setStatus] = useState('loading'); // loading | ready | error
  const [refreshing, setRefreshing] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState(null);
  const page = useRef(0);
  const totalPages = useRef(1);
  const generation = useRef(0);
  const fetchRef = useRef(fetchPage);
  // Always call the latest fetchPage (it may close over the current filters)
  useEffect(() => {
    fetchRef.current = fetchPage;
  });

  const load = useCallback(async (mode) => {
    const gen = ++generation.current;
    if (mode === 'refresh') setRefreshing(true);
    else setStatus('loading');
    setError(null);
    try {
      const result = await fetchRef.current(0);
      if (gen !== generation.current) return;
      page.current = 0;
      totalPages.current = result.totalPages ?? 1;
      setItems(result.items || []);
      setStatus('ready');
    } catch (err) {
      if (gen !== generation.current) return;
      setError(errorMessage(err, "Couldn't load this. Pull down to try again."));
      setStatus((s) => (mode === 'refresh' && s === 'ready' ? 'ready' : 'error'));
    } finally {
      if (gen === generation.current) setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    if (enabled) load('first');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enabled, ...deps]);

  const loadMore = useCallback(async () => {
    if (loadingMore || status !== 'ready' || page.current + 1 >= totalPages.current) return;
    const gen = generation.current;
    setLoadingMore(true);
    try {
      const next = page.current + 1;
      const result = await fetchRef.current(next);
      if (gen !== generation.current) return;
      page.current = next;
      totalPages.current = result.totalPages ?? totalPages.current;
      setItems((prev) => {
        const seen = new Set(prev.map(idOf));
        return [...prev, ...(result.items || []).filter((x) => !seen.has(idOf(x)))];
      });
    } catch {
      // Leave the list as it is; scrolling again retries
    } finally {
      setLoadingMore(false);
    }
  }, [loadingMore, status, idOf]);

  const remove = useCallback((predicate) => setItems((prev) => prev.filter((x) => !predicate(x))), []);

  return {
    items,
    setItems,
    status,
    error,
    refreshing,
    loadingMore,
    hasMore: page.current + 1 < totalPages.current,
    refresh: () => load('refresh'),
    retry: () => load('first'),
    loadMore,
    remove,
  };
}
