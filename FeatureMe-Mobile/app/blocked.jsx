// Blocked accounts: everyone you've blocked, with Unblock. Opened from Settings.
import React, { useEffect, useState } from 'react';
import { FlatList, Pressable, RefreshControl, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Screen } from '../components/Chrome';
import { Avatar, Button, EmptyState, Loading, ScreenHeader } from '../components/ui/kit';
import { doUnblock } from '../components/Sheets';
import { colors, space, type } from '../theme';
import { getBlockedList, useBlocked } from '../services/session';
import useProfilePics from '../utils/useProfilePics';

const nameOf = (x) => (typeof x === 'string' ? x : x?.userName);

export default function Blocked() {
  const blocked = useBlocked();
  const [names, setNames] = useState(null);
  const [failed, setFailed] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    getBlockedList()
      .then((list) => { setNames(list.map(nameOf).filter(Boolean)); setFailed(false); })
      .catch(() => setFailed(true))
      .finally(() => setRefreshing(false));
  }, [version]);

  // Unblocking updates the shared blocked set right away, so the row disappears without reloading
  const visible = (names || [...blocked]).filter((n) => blocked.has(n));
  const pics = useProfilePics(visible);

  return (
    <Screen>
      <ScreenHeader title="Blocked accounts" subtitle={visible.length ? `${visible.length} blocked` : undefined} />
      {names === null && !failed ? <Loading /> : (
        <FlatList
          data={visible}
          keyExtractor={(n) => n}
          contentContainerStyle={{ padding: space[4], flexGrow: 1 }}
          ListHeaderComponent={visible.length ? (
            <Text style={[type.small, { marginBottom: space[3] }]}>
              They can't follow you, message you or comment on your posts, and you won't see their posts or messages. They aren't notified that you blocked them.
            </Text>
          ) : null}
          renderItem={({ item }) => (
            <View style={styles.row}>
              <Pressable onPress={() => router.push(`/profile/${encodeURIComponent(item)}`)} style={styles.who} accessibilityRole="link" accessibilityLabel={`@${item}'s profile`}>
                <Avatar uri={pics[item]} name={item} size={44} />
                <Text style={[type.bodyStrong, { flex: 1 }]} numberOfLines={1}>{item}</Text>
              </Pressable>
              <Button title="Unblock" size="sm" variant="secondary" onPress={() => doUnblock(item)} accessibilityLabel={`Unblock @${item}`} />
            </View>
          )}
          ItemSeparatorComponent={() => <View style={styles.divider} />}
          ListEmptyComponent={failed
            ? <EmptyState icon="wifi-off" title="Couldn't load blocked accounts" text="Check your connection and pull down to try again." />
            : <EmptyState icon="slash" title="You haven't blocked anyone" text="Block someone from their profile, a comment or a message, and they'll show up here." />}
          refreshControl={<RefreshControl refreshing={refreshing} onRefresh={() => { setRefreshing(true); setVersion((v) => v + 1); }} tintColor={colors.accent} />}
        />
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 10 },
  who: { flex: 1, minWidth: 0, flexDirection: 'row', alignItems: 'center', gap: 12 },
  divider: { height: StyleSheet.hairlineWidth, backgroundColor: colors.border, marginLeft: 56 },
});
