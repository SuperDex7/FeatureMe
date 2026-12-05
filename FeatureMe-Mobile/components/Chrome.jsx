// App chrome: the tab bar, the mini player, the timeout notice, and the Screen wrapper.
import React from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context';
import { Artwork, Badge, Icon, Notice } from './ui/kit';
import { colors, radius, type, fonts } from '../theme';
import { useAudio } from '../contexts/AudioContext';
import { timedOutUntil, useSession } from '../services/session';
import { untilText } from '../utils/format';

export function MiniPlayer({ style }) {
  const audio = useAudio();
  const { track } = audio;
  if (!track) return null;
  const progress = audio.duration > 0 ? Math.min(1, audio.position / audio.duration) : 0;
  return (
    <Pressable
      onPress={() => router.push('/player')}
      accessibilityRole="button"
      accessibilityLabel={`Now playing: ${track.title} by ${track.author?.userName}. Open player`}
      style={[styles.mini, style]}
    >
      <Artwork seed={track.id + track.title} image={track.author?.banner} size={42} rounded={8} />
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text style={type.smallStrong} numberOfLines={1}>{track.title}</Text>
        <Text style={type.tiny} numberOfLines={1}>{track.author?.userName}</Text>
      </View>
      <Pressable
        onPress={audio.toggle}
        accessibilityRole="button"
        accessibilityLabel={audio.playing ? 'Pause' : 'Play'}
        style={styles.miniPlay}
        hitSlop={6}
      >
        <Icon name={audio.playing ? 'pause' : 'play'} size={18} color={colors.bg} style={audio.playing ? null : { marginLeft: 2 }} />
      </Pressable>
      <Pressable onPress={audio.stop} accessibilityRole="button" accessibilityLabel="Close player" style={styles.miniClose} hitSlop={6}>
        <Icon name="x" size={18} color={colors.muted} />
      </Pressable>
      <View style={styles.track} pointerEvents="none">
        <View style={[styles.fill, { width: `${progress * 100}%` }]} />
      </View>
    </Pressable>
  );
}

const TABS = [
  { name: 'feed', label: 'Feed', icon: 'home' },
  { name: 'discover', label: 'Discover', icon: 'compass' },
  { name: 'create', label: 'Create', icon: 'plus' },
  { name: 'messages', label: 'Messages', icon: 'message-circle' },
  { name: 'me', label: 'Profile', icon: 'user' },
];

/** Custom tab bar for app/(tabs)/_layout.jsx, with the mini player above it */
export function TabBar({ state, emitter, navigateToTab, navigation }) {
  // expo-router 58.0.34 passes emitter + navigateToTab; older versions passed navigation
  const events = emitter || navigation;
  const insets = useSafeAreaInsets();
  const active = state.routes[state.index]?.name;
  return (
    <View style={{ backgroundColor: colors.bg }}>
      <MiniPlayer style={{ marginHorizontal: 10, marginBottom: 8 }} />
      <View style={[styles.bar, { paddingBottom: Math.max(insets.bottom, 8) }]} accessibilityRole="tablist">
        {TABS.map((tab) => {
          const on = active === tab.name;
          if (tab.name === 'create') {
            return (
              <Pressable key={tab.name} onPress={() => router.push('/create-post')} accessibilityRole="button" accessibilityLabel="Create post" style={styles.tab}>
                <View style={styles.create}><Icon name="plus" size={22} color={colors.accentInk} /></View>
              </Pressable>
            );
          }
          const route = state.routes.find((r) => r.name === tab.name);
          const onPress = () => {
            const event = events?.emit({ type: 'tabPress', target: route?.key, canPreventDefault: true });
            if (on || event?.defaultPrevented) return;
            if (navigateToTab && route) navigateToTab(route.key);
            else navigation?.navigate(tab.name);
          };
          return (
            <Pressable
              key={tab.name}
              onPress={onPress}
              accessibilityRole="tab"
              accessibilityState={{ selected: on }}
              accessibilityLabel={tab.label}
              style={styles.tab}
            >
              <Icon name={tab.icon} size={22} color={on ? colors.accent : colors.muted} />
              <Text style={[styles.tabText, on && { color: colors.text }]}>{tab.label}</Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

/** "You're timed out until ..." shown at the top of the main screens */
export function TimeoutNotice({ style }) {
  const { user } = useSession();
  const until = timedOutUntil(user);
  if (!until) return null;
  return (
    <Notice tone="warning" icon="clock" style={style}>
      You're timed out until {untilText(until)}. You can look around, but can't post, comment, message, like, follow or buy until then.
    </Notice>
  );
}

/** A full screen with safe areas. player: show the mini player at the bottom (pushed screens). */
export function Screen({ children, player = true, edges = ['top'], style }) {
  const insets = useSafeAreaInsets();
  const audio = useAudio();
  const showPlayer = player && Boolean(audio.track);
  return (
    <SafeAreaView edges={edges} style={[{ flex: 1, backgroundColor: colors.bg }, style]}>
      <View style={{ flex: 1 }}>{children}</View>
      {showPlayer ? <MiniPlayer style={{ marginHorizontal: 10, marginTop: 6, marginBottom: Math.max(insets.bottom, 10) }} /> : null}
    </SafeAreaView>
  );
}

/** Bell with the live count of notifications plus waiting feature requests */
export function ActivityBell({ count }) {
  return (
    <Pressable
      onPress={() => router.push('/activity')}
      accessibilityRole="button"
      accessibilityLabel={count ? `Activity, ${count} new` : 'Activity'}
      style={({ pressed }) => [styles.bell, pressed && { opacity: 0.7 }]}
    >
      <Icon name="bell" size={20} />
      {count ? <Badge count={count} style={{ position: 'absolute', top: -3, right: -3 }} /> : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  mini: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    padding: 8,
    paddingBottom: 10,
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    borderRadius: radius.lg,
    overflow: 'hidden',
  },
  miniPlay: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.text, alignItems: 'center', justifyContent: 'center' },
  miniClose: { width: 32, height: 40, alignItems: 'center', justifyContent: 'center' },
  track: { position: 'absolute', left: 12, right: 12, bottom: 3, height: 2, borderRadius: 1, backgroundColor: colors.surface3 },
  fill: { height: 2, borderRadius: 1, backgroundColor: colors.accent },
  bar: { flexDirection: 'row', backgroundColor: colors.bar, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border, paddingTop: 4, paddingHorizontal: 4 },
  tab: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 3, minHeight: 50 },
  tabText: { fontSize: 11, fontWeight: '500', color: colors.muted, fontFamily: fonts.w500 },
  create: { width: 48, height: 34, borderRadius: radius.md, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center' },
  bell: { width: 44, height: 44, borderRadius: 22, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center' },
});
