import React from 'react';
import { Redirect, router } from 'expo-router';
import { Screen } from '../components/Chrome';
import { Button, EmptyState } from '../components/ui/kit';
import { useSession } from '../services/session';

export default function NotFound() {
  const { status } = useSession();
  // A members-only link opened while logged out (or just logged out): start at the welcome screen
  if (status === 'out') return <Redirect href="/" />;
  return (
    <Screen player={false}>
      <EmptyState
        icon="compass"
        title="That page doesn't exist"
        text="The link may be old or mistyped."
        action={<Button title="Go home" onPress={() => router.replace('/')} />}
        style={{ flex: 1, justifyContent: 'center' }}
      />
    </Screen>
  );
}
