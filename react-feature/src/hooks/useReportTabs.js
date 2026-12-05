import { useCallback, useEffect, useRef, useState } from "react";

const EMPTY = { items: [], page: 0, hasMore: false, state: "loading" };

/**
 * An Open / Closed list of reports for the admin page. Each tab is loaded once
 * and remembered, so switching back and forth doesn't fetch again. Closing a
 * report takes it off Open and makes Closed load fresh next time.
 *
 * fetchPage(status, page) resolves to { items, openCount, hasMore }.
 * onError(err) may return true to say it handled the error itself.
 */
export default function useReportTabs(fetchPage, onError) {
  const [tab, setTab] = useState("open");
  const [tabs, setTabs] = useState({ open: EMPTY, closed: null });
  const [openCount, setOpenCount] = useState(0);
  // Which load is the latest for each tab, so a slow old one can't overwrite it
  const latest = useRef({ open: 0, closed: 0 });

  const load = useCallback((status, page) => {
    const ticket = ++latest.current[status];
    setTabs((prev) => ({ ...prev, [status]: { ...(prev[status] || EMPTY), state: "loading" } }));
    fetchPage(status, page)
      .then((data) => {
        if (latest.current[status] !== ticket) return;
        setTabs((prev) => ({
          ...prev,
          [status]: {
            items: page === 0 ? data.items : [...(prev[status]?.items || []), ...data.items],
            page,
            hasMore: data.hasMore,
            state: "ready",
          },
        }));
        setOpenCount(data.openCount);
      })
      .catch((err) => {
        if (latest.current[status] !== ticket) return;
        if (onError?.(err)) return;
        setTabs((prev) => ({ ...prev, [status]: { ...(prev[status] || EMPTY), state: "error" } }));
      });
  }, [fetchPage, onError]);

  useEffect(() => { load("open", 0); }, [load]);

  const switchTab = (next) => {
    if (next === tab) return;
    setTab(next);
    if (!tabs[next]) load(next, 0);
  };

  const removeOpen = (id) => {
    setTabs((prev) => ({ open: { ...prev.open, items: prev.open.items.filter((r) => r.id !== id) }, closed: null }));
    setOpenCount((n) => Math.max(0, n - 1));
  };

  const current = tabs[tab] || EMPTY;
  return {
    tab,
    switchTab,
    openCount,
    items: current.items,
    hasMore: current.hasMore,
    state: current.state,
    loadMore: () => load(tab, current.page + 1),
    retry: () => load(tab, 0),
    removeOpen,
  };
}
