import React from 'react';
import { useLocalSearchParams } from 'expo-router';
import ProfileView from '../../components/ProfileView';
import { Screen } from '../../components/Chrome';
import { useSession } from '../../services/session';

export default function Profile() {
  const { username } = useLocalSearchParams();
  const { user: me } = useSession();
  const name = decodeURIComponent(String(username || ''));
  return (
    <Screen edges={[]}>
      <ProfileView userName={name} isMe={me?.userName === name} />
    </Screen>
  );
}
