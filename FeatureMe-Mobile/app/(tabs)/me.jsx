import React from 'react';
import { View } from 'react-native';
import ProfileView from '../../components/ProfileView';
import { Loading } from '../../components/ui/kit';
import { useSession } from '../../services/session';
import { colors } from '../../theme';

export default function MyProfile() {
  const { user } = useSession();
  return (
    <View style={{ flex: 1, backgroundColor: colors.bg }}>
      {user ? <ProfileView userName={user.userName} isMe /> : <Loading />}
    </View>
  );
}
