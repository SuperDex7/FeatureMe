import React, { useState } from 'react';
import { Alert, Pressable, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Avatar, Button } from './ui/kit';
import { colors, type, fonts } from '../theme';
import { toggleFollow } from '../services/content';
import { refreshMe, useSession } from '../services/session';
import { errorMessage } from '../services/api';

export function PlusMark() {
  return (
    <View style={styles.plus} accessibilityLabel="Plus member">
      <Text style={styles.plusText}>PLUS</Text>
    </View>
  );
}

export function UserRow({ user, detail, right, onPress }) {
  const name = user.userName;
  return (
    <Pressable
      onPress={onPress || (() => router.push(`/profile/${encodeURIComponent(name)}`))}
      accessibilityRole="button"
      accessibilityLabel={`${name}${detail ? `, ${detail}` : ''}`}
      style={({ pressed }) => [styles.row, pressed && { opacity: 0.7 }]}
    >
      <Avatar uri={user.profilePic} name={name} size={44} />
      <View style={{ flex: 1, minWidth: 0 }}>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
          <Text style={type.bodyStrong} numberOfLines={1}>{name}</Text>
          {user.role === 'USERPLUS' ? <PlusMark /> : null}
        </View>
        {detail ? <Text style={type.small} numberOfLines={1}>{detail}</Text> : null}
      </View>
      {right}
    </Pressable>
  );
}

/** Follow / Following toggle. Calls onChange(nowFollowing). */
export function FollowButton({ userName, following, onChange, size = 'sm', style }) {
  const { user: me } = useSession();
  const [busy, setBusy] = useState(false);
  if (!me || me.userName === userName) return null;
  const press = async () => {
    setBusy(true);
    try {
      await toggleFollow(userName);
      onChange?.(!following);
      refreshMe().catch(() => {});
    } catch (err) {
      Alert.alert(following ? "Couldn't unfollow" : "Couldn't follow", errorMessage(err));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Button
      title={following ? 'Following' : 'Follow'}
      variant={following ? 'secondary' : 'primary'}
      size={size}
      onPress={press}
      loading={busy}
      style={style}
      accessibilityLabel={following ? `Unfollow ${userName}` : `Follow ${userName}`}
    />
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 60, paddingVertical: 6 },
  plus: { paddingHorizontal: 5, paddingVertical: 1, borderRadius: 4, backgroundColor: colors.premiumSoft },
  plusText: { color: colors.premium, fontSize: 9, fontWeight: '800', letterSpacing: 0.6, fontFamily: fonts.w800 },
});
