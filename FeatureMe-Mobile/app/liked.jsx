import React from 'react';
import { ActivityIndicator, FlatList, RefreshControl } from 'react-native';
import { Screen } from '../components/Chrome';
import { Button, EmptyState, Loading, ScreenHeader } from '../components/ui/kit';
import PostCard from '../components/PostCard';
import { colors, space } from '../theme';
import { getLikedPosts } from '../services/content';
import { useBlocked } from '../services/session';
import usePaged from '../utils/usePaged';

export default function Liked() {
  const blocked = useBlocked();
  const list = usePaged((page) => getLikedPosts(page));
  const posts = list.items.filter((p) => !blocked.has(p.author?.userName));
  return (
    <Screen>
      <ScreenHeader title="Liked tracks" />
      <FlatList
        data={posts}
        keyExtractor={(p) => p.id}
        renderItem={({ item }) => <PostCard post={item} onRemoved={() => list.remove((p) => p.id === item.id)} />}
        contentContainerStyle={{ padding: space[4], gap: space[4], flexGrow: 1 }}
        ListEmptyComponent={
          list.status === 'loading' ? <Loading style={{ paddingTop: 60 }} />
            : list.status === 'error' ? <EmptyState icon="wifi-off" title="Couldn't load your likes" text={list.error} action={<Button title="Try again" variant="secondary" onPress={list.retry} />} />
              : <EmptyState icon="heart" title="No liked tracks yet" text="Tap the heart on a track to save it here." />
        }
        ListFooterComponent={list.loadingMore ? <ActivityIndicator color={colors.accent} style={{ marginVertical: 20 }} /> : null}
        onEndReached={list.loadMore}
        onEndReachedThreshold={0.5}
        refreshControl={<RefreshControl refreshing={list.refreshing} onRefresh={list.refresh} tintColor={colors.accent} colors={[colors.accent]} />}
      />
    </Screen>
  );
}
