// Website pages the app doesn't have (terms, selling, purchases...) open in a browser.
import React, { useEffect } from 'react';
import { router, useLocalSearchParams } from 'expo-router';
import { Loading } from '../components/ui/kit';
import { openWebsite } from '../utils/links';

export default function OpenWebsite() {
  const { path } = useLocalSearchParams();
  useEffect(() => {
    const target = typeof path === 'string' && path.startsWith('/') ? path : '/';
    openWebsite(target).finally(() => {
      if (router.canGoBack()) router.back();
      else router.replace('/');
    });
  }, [path]);
  return <Loading />;
}
