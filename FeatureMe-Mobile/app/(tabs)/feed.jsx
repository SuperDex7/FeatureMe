import React, { useState } from 'react';
import { ActivityIndicator, FlatList, RefreshControl, StyleSheet, Text, View } from 'react-native';
import { Image } from 'expo-image';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import PostCard from '../../components/PostCard';
import { ActivityBell, TimeoutNotice } from '../../components/Chrome';
import { Button, Chip, EmptyState, IconButton, Loading } from '../../components/ui/kit';
import { colors, space, fonts } from '../../theme';
import { getFeed } from '../../services/content';
import { useBlocked } from '../../services/session';
import { useNotifications } from '../../services/notifications';
import usePaged from '../../utils/usePaged';

const SORTS = [
  { value: 'time', label: 'Newest' },
  { value: 'likes', label: 'Most liked' },
];

function FeedHeader() {
  const { total, requests } = useNotifications();
  return (
    <View style={styles.header}>
      <Image source={require('../../assets/images/PNGs/Logo-Gradient.png')} style={styles.logo} contentFit="contain" accessibilityIgnoresInvertColors />
      <Text style={styles.brand} accessibilityRole="header">FeatureMe</Text>
      <IconButton icon="search" label="Search" onPress={() => router.push('/discover')} />
      <ActivityBell count={total + requests} />
    </View>
  );
}

export default function Feed() {
  const [sort, setSort] = useState('time');
  const blocked = useBlocked();
  const list = usePaged((page) => getFeed({ page, sort }), [sort]);
  const posts = list.items.filter((p) => !blocked.has(p.author?.userName));

  return (
    <SafeAreaView edges={['top']} style={styles.screen}>
      <FlatList
        data={posts}
        keyExtractor={(p) => p.id}
        renderItem={({ item }) => <PostCard post={item} onRemoved={() => list.remove((p) => p.id === item.id)} />}
        ItemSeparatorComponent={() => <View style={{ height: 14 }} />}
        contentContainerStyle={styles.content}
        ListHeaderComponent={(
          <View style={{ gap: 12, marginBottom: 14 }}>
            <FeedHeader />
            <TimeoutNotice />
            <View style={styles.sorts} accessibilityRole="tablist">
              {SORTS.map((s) => (
                <Chip key={s.value} label={s.label} selected={sort === s.value} onPress={() => setSort(s.value)} />
              ))}
            </View>
          </View>
        )}
        ListEmptyComponent={
          list.status === 'loading' ? <Loading style={{ paddingTop: 60 }} />
            : list.status === 'error' ? (
              <EmptyState icon="wifi-off" title="Couldn't load the feed" text={list.error} action={<Button title="Try again" onPress={list.retry} variant="secondary" />} />
            ) : (
              <EmptyState title="Nothing here yet" text="Be the first to share a track." action={<Button title="Create a post" icon="plus" onPress={() => router.push('/create-post')} />} />
            )
        }
        ListFooterComponent={list.loadingMore ? <ActivityIndicator color={colors.accent} style={{ marginVertical: 20 }} /> : null}
        onEndReached={list.loadMore}
        onEndReachedThreshold={0.6}
        refreshControl={<RefreshControl refreshing={list.refreshing} onRefresh={list.refresh} tintColor={colors.accent} colors={[colors.accent]} />}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  content: { paddingHorizontal: space[4], paddingBottom: space[6] },
  header: { flexDirection: 'row', alignItems: 'center', gap: 10, paddingTop: 6 },
  logo: { width: 30, height: 30 },
  brand: { flex: 1, color: colors.text, fontSize: 21, fontWeight: '800', letterSpacing: -0.4, fontFamily: fonts.w800 },
  sorts: { flexDirection: 'row', gap: 8 },
});
