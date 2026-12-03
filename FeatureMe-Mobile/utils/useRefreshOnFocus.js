import { useCallback, useEffect, useRef } from 'react';
import { useFocusEffect } from 'expo-router';

/** Calls refresh() when the screen comes back into view (not on the first show) */
export default function useRefreshOnFocus(refresh) {
  const latest = useRef(refresh);
  const first = useRef(true);
  useEffect(() => {
    latest.current = refresh;
  });
  useFocusEffect(useCallback(() => {
    if (first.current) {
      first.current = false;
      return;
    }
    latest.current?.();
  }, []));
}
