import React, { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, Pressable, RefreshControl, StyleSheet, Text, View } from 'react-native';
import { router, useLocalSearchParams } from 'expo-router';
import { Screen } from '../components/Chrome';
import PushPrompt from '../components/PushPrompt';
import { Artwork, Avatar, Button, Card, EmptyState, Icon, IconButton, Loading, ScreenHeader, Segmented } from '../components/ui/kit';
import { FeatLine, PlayButton } from '../components/PostCard';
import { colors, space, type } from '../theme';
import { errorMessage } from '../services/api';
import { approveFeature, getPendingFeatures, rejectFeature } from '../services/content';
import {
  clearNotifications, loadMoreNotifications, refreshRequests, reloadNotifications, removeNotification, useNotifications,
} from '../services/notifications';
import { refreshMe, useBlocked } from '../services/session';
import { timeAgo } from '../utils/format';

export default function Activity() {
  const params = useLocalSearchParams();
  const { total, requests } = useNotifications();
  const [tab, setTab] = useState(params.tab === 'requests' || (requests > 0 && params.tab !== 'notifications') ? 'requests' : 'notifications');

  return (
    <Screen>
      <ScreenHeader
        title="Activity"
        right={tab === 'notifications' && total > 0 ? (
          <Button title="Clear all" variant="ghost" size="sm" onPress={() => Alert.alert('Clear all notifications?', undefined, [
            { text: 'Cancel', style: 'cancel' },
            { text: 'Clear all', style: 'destructive', onPress: clearNotifications },
          ])} />
        ) : undefined}
      />
      <Segmented
        options={[
          { value: 'notifications', label: 'Notifications', count: total },
          { value: 'requests', label: 'Requests', count: requests },
        ]}
        value={tab}
        onChange={setTab}
        style={{ margin: space[4], marginBottom: space[2] }}
      />
      <PushPrompt style={{ marginHorizontal: space[4], marginBottom: space[2] }} />
      {tab === 'requests' ? <Requests /> : <Notifications />}
    </Screen>
  );
}

function target(n) {
  if (n.notiType === 'POST' && n.id) return `/post/${encodeURIComponent(n.id)}`;
  if (n.notiType === 'CHAT' && n.id) return `/chat/${encodeURIComponent(n.id)}`;
  if (n.userName) return `/profile/${encodeURIComponent(n.userName)}`;
  return null;
}

const ICONS = { POST: 'music', CHAT: 'message-circle', PROFILE: 'user' };

function Notifications() {
  const { items, status, hasMore } = useNotifications();
  const blocked = useBlocked();
  const [refreshing, setRefreshing] = useState(false);
  const shown = items.filter((n) => !blocked.has(n.userName));

  return (
    <FlatList
      data={shown}
      keyExtractor={(n, i) => n.notificationId || `${n.id}-${n.time}-${i}`}
      renderItem={({ item }) => {
        const href = target(item);
        return (
          <Pressable
            onPress={() => href && router.push(href)}
            accessibilityRole="button"
            accessibilityLabel={`${item.userName || ''} ${item.noti}, ${timeAgo(item.time)}`}
            style={({ pressed }) => [styles.note, pressed && { backgroundColor: colors.surface }]}
          >
            <View>
              <Avatar name={item.userName} size={42} />
              <View style={styles.noteKind}><Icon name={ICONS[item.notiType] || 'bell'} size={11} color={colors.accentInk} /></View>
            </View>
            <View style={{ flex: 1, minWidth: 0 }}>
              <Text style={[type.body, { color: colors.text2 }]} numberOfLines={3}>
                {item.userName ? <Text style={type.bodyStrong}>{item.userName} </Text> : null}
                {item.noti}
              </Text>
              <Text style={type.tiny}>{timeAgo(item.time)}</Text>
            </View>
            <IconButton icon="x" label="Remove notification" plain size={36} iconSize={16} color={colors.muted} onPress={() => removeNotification(item.notificationId)} />
          </Pressable>
        );
      }}
      onEndReached={hasMore ? loadMoreNotifications : undefined}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={async () => { setRefreshing(true); await reloadNotifications(); setRefreshing(false); }} tintColor={colors.accent} />}
      ListFooterComponent={status === 'loadingMore' ? <ActivityIndicator color={colors.accent} style={{ margin: 16 }} /> : null}
      ListEmptyComponent={status === 'loading' ? <Loading style={{ paddingTop: 40 }} />
        : <EmptyState icon="bell" title="You're all caught up" text="Likes, comments, follows and messages show up here as they happen." />}
    />
  );
}

function Requests() {
  const [posts, setPosts] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(null); // postId being answered
  const [refreshing, setRefreshing] = useState(false);
  const { requests } = useNotifications();

  const load = () => getPendingFeatures()
    .then((list) => { setPosts(list); setError(null); })
    .catch((err) => setError(errorMessage(err)));

  useEffect(() => { load(); }, []);
  // A new request arrived live
  useEffect(() => {
    if (posts && requests !== posts.length) load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [requests]);

  const answer = async (post, approve) => {
    setBusy(post.id);
    try {
      if (approve) await approveFeature(post.id);
      else await rejectFeature(post.id);
      setPosts((list) => list.filter((p) => p.id !== post.id));
      refreshRequests();
      if (approve) refreshMe().catch(() => {});
    } catch (err) {
      Alert.alert(approve ? "Couldn't approve" : "Couldn't decline", errorMessage(err));
    } finally {
      setBusy(null);
    }
  };

  if (!posts && !error) return <Loading />;
  if (error && !posts) {
    return <EmptyState icon="wifi-off" title="Couldn't load requests" text={error} action={<Button title="Try again" variant="secondary" onPress={load} />} />;
  }

  return (
    <FlatList
      data={posts}
      keyExtractor={(p) => p.id}
      contentContainerStyle={{ padding: space[4], gap: 12 }}
      ListHeaderComponent={posts.length ? (
        <Text style={type.small}>Artists who want to feature you on a post. Approve to appear on it.</Text>
      ) : null}
      renderItem={({ item }) => (
        <Card style={{ gap: 12 }}>
          <Pressable onPress={() => router.push(`/post/${item.id}`)} style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }} accessibilityRole="button" accessibilityLabel={`Open ${item.title}`}>
            <Artwork seed={item.id + item.title} image={item.author?.banner} size={58} rounded={10} />
            <View style={{ flex: 1, minWidth: 0 }}>
              <Text style={type.bodyStrong} numberOfLines={1}>{item.title}</Text>
              <Text style={type.small} numberOfLines={1}>from <Text style={type.smallStrong}>{item.author?.userName}</Text> · {timeAgo(item.time)}</Text>
              <FeatLine features={item.features} />
            </View>
            <PlayButton post={item} size={44} />
          </Pressable>
          <View style={{ flexDirection: 'row', gap: 8 }}>
            <Button title="Approve" onPress={() => answer(item, true)} loading={busy === item.id} disabled={Boolean(busy)} style={{ flex: 1 }} />
            <Button title="Decline" variant="secondary" onPress={() => answer(item, false)} disabled={Boolean(busy)} style={{ flex: 1 }} />
          </View>
        </Card>
      )}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={async () => { setRefreshing(true); await load(); await refreshRequests(); setRefreshing(false); }} tintColor={colors.accent} />}
      ListEmptyComponent={<EmptyState icon="users" title="No requests" text="When an artist wants to feature you on a track, it shows up here." />}
    />
  );
}

const styles = StyleSheet.create({
  note: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: space[4], paddingVertical: 10 },
  noteKind: { position: 'absolute', right: -2, bottom: -2, width: 18, height: 18, borderRadius: 9, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center', borderWidth: 2, borderColor: colors.bg },
});
