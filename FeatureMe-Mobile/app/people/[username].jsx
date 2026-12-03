import React, { useState } from 'react';
import { ActivityIndicator, FlatList, View } from 'react-native';
import { useLocalSearchParams } from 'expo-router';
import { Screen } from '../../components/Chrome';
import { EmptyState, Loading, ScreenHeader, Segmented } from '../../components/ui/kit';
import { UserRow } from '../../components/People';
import { colors, space } from '../../theme';
import { getFollowers, getFollowing } from '../../services/content';
import { useBlocked } from '../../services/session';
import usePaged from '../../utils/usePaged';

export default function People() {
  const params = useLocalSearchParams();
  const name = decodeURIComponent(String(params.username || ''));
  const [kind, setKind] = useState(params.type === 'following' ? 'following' : 'followers');
  const blocked = useBlocked();
  const list = usePaged(
    (page) => (kind === 'followers' ? getFollowers(name, page) : getFollowing(name, page)),
    [name, kind],
    { idOf: (u) => u.userName },
  );
  const people = list.items.filter((u) => !blocked.has(u.userName));

  return (
    <Screen>
      <ScreenHeader title={`@${name}`} />
      <Segmented
        options={[{ value: 'followers', label: 'Followers' }, { value: 'following', label: 'Following' }]}
        value={kind}
        onChange={setKind}
        style={{ margin: space[4] }}
      />
      <FlatList
        data={people}
        keyExtractor={(u) => u.userName}
        renderItem={({ item }) => <UserRow user={item} />}
        contentContainerStyle={{ paddingHorizontal: space[4], paddingBottom: space[6] }}
        onEndReached={list.loadMore}
        ListFooterComponent={list.loadingMore ? <ActivityIndicator color={colors.accent} style={{ margin: 16 }} /> : <View />}
        ListEmptyComponent={list.status === 'loading' ? <Loading style={{ paddingTop: 40 }} />
          : <EmptyState icon="users" title={kind === 'followers' ? 'No followers yet' : 'Not following anyone yet'} />}
      />
    </Screen>
  );
}
