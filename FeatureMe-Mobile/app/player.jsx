import React, { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View, useWindowDimensions } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Artwork, Button, EmptyState, Icon, IconButton } from '../components/ui/kit';
import { FeatLine, LikeButton, sharePost } from '../components/PostCard';
import { colors, radius, space, type, fonts } from '../theme';
import { useAudio } from '../contexts/AudioContext';
import { duration } from '../utils/format';

function SeekBar({ position, length, onSeek }) {
  const [width, setWidth] = useState(1);
  const [drag, setDrag] = useState(null); // 0..1 while dragging
  const ratio = drag ?? (length > 0 ? Math.min(1, position / length) : 0);
  const at = (x) => Math.max(0, Math.min(1, x / width));
  return (
    <View
      onLayout={(e) => setWidth(e.nativeEvent.layout.width || 1)}
      onStartShouldSetResponder={() => length > 0}
      onMoveShouldSetResponder={() => length > 0}
      onResponderGrant={(e) => setDrag(at(e.nativeEvent.locationX))}
      onResponderMove={(e) => setDrag(at(e.nativeEvent.locationX))}
      onResponderRelease={(e) => {
        onSeek(at(e.nativeEvent.locationX) * length);
        setDrag(null);
      }}
      onResponderTerminate={() => setDrag(null)}
      accessible
      accessibilityRole="adjustable"
      accessibilityLabel="Position"
      accessibilityValue={{ text: `${duration(position)} of ${duration(length)}` }}
      accessibilityActions={[{ name: 'increment' }, { name: 'decrement' }]}
      onAccessibilityAction={(e) => onSeek(position + (e.nativeEvent.actionName === 'increment' ? 15 : -15))}
      style={styles.seek}
    >
      <View style={styles.seekTrack} pointerEvents="none">
        <View style={[styles.seekFill, { width: `${ratio * 100}%` }]} />
      </View>
      <View style={[styles.knob, { left: `${ratio * 100}%` }]} pointerEvents="none" />
    </View>
  );
}

/**
 * The player is a pop-up: close it before opening a profile or post, so that screen opens
 * full size with its own back button instead of inside the pop-up.
 */
function leaveTo(path) {
  router.back();
  setTimeout(() => router.push(path), 50);
}

export default function Player() {
  const audio = useAudio();
  const { track } = audio;
  const { width, height } = useWindowDimensions();
  // Square artwork that leaves room for the controls on short phones
  const artSize = Math.min(width - 48, height * 0.42, 420);
  const close = () => (router.canGoBack() ? router.back() : router.replace('/feed'));

  if (!track) {
    return (
      <SafeAreaView style={styles.screen}>
        <IconButton icon="chevron-down" label="Close player" plain iconSize={28} onPress={close} style={{ margin: 8 }} />
        <EmptyState icon="music" title="Nothing playing" text="Tap play on a track to listen." />
      </SafeAreaView>
    );
  }

  const isPost = !track.noView;
  const playing = audio.playing;

  return (
    <SafeAreaView style={styles.screen} edges={['top', 'bottom']}>
      <View style={styles.top}>
        <IconButton icon="chevron-down" label="Close player" plain iconSize={28} onPress={close} />
        <Text style={[type.small, { flex: 1, textAlign: 'center' }]}>Now playing</Text>
        {isPost ? <IconButton icon="share" label="Share" plain onPress={() => sharePost(track)} /> : <View style={{ width: 44 }} />}
      </View>

      <View style={styles.body}>
        <Artwork seed={track.id + track.title} image={track.author?.banner} size={artSize} style={styles.art} rounded={radius.lg}>
          <View style={{ flex: 1, justifyContent: 'flex-end', padding: 18 }}>
            <Text style={styles.artTitle} numberOfLines={3}>{track.title}</Text>
          </View>
        </Artwork>

        <View style={styles.meta}>
          <View style={{ flex: 1, minWidth: 0 }}>
            <Text style={type.title} numberOfLines={2}>{track.title}</Text>
            <Pressable onPress={() => leaveTo(`/profile/${encodeURIComponent(track.author?.userName)}`)} accessibilityRole="link">
              <Text style={[type.body, { color: colors.text, fontWeight: '600', fontFamily: fonts.w600 }]}>{track.author?.userName}</Text>
            </Pressable>
            <FeatLine features={track.features} style={{ fontSize: 14, fontFamily: fonts.w400 }} onOpenProfile={(name) => leaveTo(`/profile/${encodeURIComponent(name)}`)} />
          </View>
          {isPost ? <LikeButton post={track} size={24} showCount={false} /> : null}
        </View>

        <View>
          <SeekBar position={audio.position} length={audio.duration} onSeek={audio.seek} />
          <View style={styles.times}>
            <Text style={type.tiny}>{duration(audio.position)}</Text>
            <Text style={type.tiny}>{duration(audio.duration)}</Text>
          </View>
        </View>

        <View style={styles.controls}>
          <IconButton icon="rotate-ccw" label="Back 15 seconds" plain iconSize={26} onPress={() => audio.skip(-15)} />
          <Pressable onPress={audio.toggle} accessibilityRole="button" accessibilityLabel={playing ? 'Pause' : 'Play'} style={styles.bigPlay}>
            {audio.buffering && !playing ? <ActivityIndicator color={colors.bg} /> : (
              <Icon name={playing ? 'pause' : 'play'} size={30} color={colors.bg} style={playing ? null : { marginLeft: 4 }} />
            )}
          </Pressable>
          <IconButton icon="rotate-cw" label="Forward 15 seconds" plain iconSize={26} onPress={() => audio.skip(15)} />
        </View>
        {audio.error ? <Text style={[type.small, { color: colors.danger, textAlign: 'center' }]}>{audio.error}</Text> : null}
      </View>

      {isPost ? (
        <View style={styles.footer}>
          <Button
            title="Open track"
            variant="secondary"
            icon="message-circle"
            onPress={() => leaveTo(`/post/${track.id}`)}
            style={{ flex: 1 }}
          />
        </View>
      ) : null}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  top: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 8 },
  body: { flex: 1, paddingHorizontal: space[6], justifyContent: 'center', gap: space[5] },
  art: { alignSelf: 'center' },
  artTitle: { color: 'rgba(255,255,255,0.92)', fontSize: 30, fontWeight: '800', letterSpacing: -0.5, fontFamily: fonts.display },
  meta: { flexDirection: 'row', alignItems: 'flex-start', gap: 12 },
  seek: { height: 32, justifyContent: 'center' },
  seekTrack: { height: 4, borderRadius: 2, backgroundColor: colors.surface3, overflow: 'hidden' },
  seekFill: { height: 4, backgroundColor: colors.accent },
  knob: { position: 'absolute', width: 16, height: 16, marginLeft: -8, borderRadius: 8, backgroundColor: colors.text, top: 8 },
  times: { flexDirection: 'row', justifyContent: 'space-between' },
  controls: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 36 },
  bigPlay: { width: 72, height: 72, borderRadius: 36, backgroundColor: colors.text, alignItems: 'center', justifyContent: 'center' },
  footer: { flexDirection: 'row', gap: 10, paddingHorizontal: space[4], paddingBottom: 8 },
});
