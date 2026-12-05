import React, { useEffect, useState } from 'react';
import { Alert, Pressable, Share, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Artwork, Avatar, Chip, Icon } from './ui/kit';
import { colors, radius, space, type, fonts } from '../theme';
import { useAudio } from '../contexts/AudioContext';
import { deletePost, toggleLike, useLikeState } from '../services/content';
import { useSession } from '../services/session';
import { WEBSITE_URL, errorMessage } from '../services/api';
import { getBuyMode } from '../services/buying';
import { confirmBlock, showActions, showReport } from './Sheets';
import { count, timeAgo } from '../utils/format';
import { PlusMark } from './People';

export function useBuyMode() {
  const [mode, setMode] = useState({ inApp: false, webLink: false });
  useEffect(() => {
    let live = true;
    getBuyMode().then((m) => { if (live) setMode(m); });
    return () => { live = false; };
  }, []);
  return mode;
}

export function sharePost(post) {
  const url = `${WEBSITE_URL}/post/${post.id}`;
  Share.share({ message: `${post.title} by ${post.author?.userName} on FeatureMe ${url}`, url }).catch(() => {});
}

/** The "..." menu for a post. onRemoved runs after it's deleted or its author is blocked. */
export function openPostMenu(post, me, onRemoved) {
  const author = post.author?.userName;
  const mine = me && author === me.userName;
  const actions = [{ label: 'Share', icon: 'share', onPress: () => sharePost(post) }];
  if (mine) {
    actions.push({
      label: 'Delete post',
      icon: 'trash-2',
      danger: true,
      onPress: () => Alert.alert('Delete this post?', "It's removed for everyone, with its likes and comments. This can't be undone.", [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete',
          style: 'destructive',
          onPress: async () => {
            try {
              await deletePost(post.id);
              onRemoved?.();
            } catch (err) {
              Alert.alert("Couldn't delete", errorMessage(err));
            }
          },
        },
      ]),
    });
  } else if (me) {
    actions.push({ label: 'Report post', icon: 'flag', onPress: () => showReport({ type: 'POST', targetId: post.id, subject: 'this track' }) });
    if (author) actions.push({ label: `Block @${author}`, icon: 'slash', danger: true, onPress: () => confirmBlock(author, () => onRemoved?.()) });
  }
  showActions({ title: post.title, actions });
}

export function FeatLine({ features, style, onOpenProfile }) {
  const open = onOpenProfile || ((name) => router.push(`/profile/${encodeURIComponent(name)}`));
  if (!features?.length) return null;
  return (
    <Text style={[styles.feat, style]} numberOfLines={1}>
      feat.{' '}
      {features.map((f, i) => (
        <Text key={f} onPress={() => open(f)} accessibilityRole="link">
          @{f}{i < features.length - 1 ? ', ' : ''}
        </Text>
      ))}
    </Text>
  );
}

export function LikeButton({ post, size = 20, showCount = true }) {
  const { status } = useSession();
  const state = useLikeState(post);
  const press = async () => {
    if (status !== 'in') {
      router.push('/login');
      return;
    }
    try {
      await toggleLike(post, state);
    } catch (err) {
      Alert.alert("Couldn't like", errorMessage(err));
    }
  };
  return (
    <Pressable
      onPress={press}
      accessibilityRole="button"
      accessibilityLabel={state.liked ? `Unlike, ${state.total} likes` : `Like, ${state.total} likes`}
      accessibilityState={{ selected: state.liked }}
      style={({ pressed }) => [styles.action, pressed && { opacity: 0.6 }]}
      hitSlop={4}
    >
      <Icon set="ion" name={state.liked ? 'heart' : 'heart-outline'} size={size + 2} color={state.liked ? colors.accent : colors.text2} />
      {showCount ? <Text style={[styles.actionText, state.liked && { color: colors.accentText }]}>{count(state.total)}</Text> : null}
    </Pressable>
  );
}

export function PlayButton({ post, size = 52 }) {
  const audio = useAudio();
  const current = audio.isCurrent(post);
  const playing = current && audio.playing;
  return (
    <Pressable
      onPress={() => audio.play(post)}
      accessibilityRole="button"
      accessibilityLabel={playing ? `Pause ${post.title}` : `Play ${post.title}`}
      style={({ pressed }) => [styles.play, { width: size, height: size, borderRadius: size / 2 }, pressed && { transform: [{ scale: 0.95 }] }]}
    >
      <Icon name={playing ? 'pause' : 'play'} size={size * 0.4} color={colors.bg} style={playing ? null : { marginLeft: 3 }} />
    </Pressable>
  );
}

export default function PostCard({ post, onRemoved }) {
  const { user: me } = useSession();
  const buyMode = useBuyMode();
  const author = post.author || {};
  const open = () => router.push(`/post/${post.id}`);
  const genres = (post.genre || []).slice(0, 2);
  const forSale = (buyMode.inApp || buyMode.webLink) && post.saleStatus === 'FOR_SALE';

  return (
    <View style={styles.card}>
      <View style={styles.head}>
        <Pressable
          onPress={() => router.push(`/profile/${encodeURIComponent(author.userName)}`)}
          style={styles.who}
          accessibilityRole="link"
          accessibilityLabel={`${author.userName}'s profile`}
        >
          <Avatar uri={author.profilePic} name={author.userName} size={36} />
          <View style={{ flex: 1, minWidth: 0 }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 5 }}>
              <Text style={[type.smallStrong, { flexShrink: 1 }]} numberOfLines={1}>{author.userName}</Text>
              {author.role === 'USERPLUS' ? <PlusMark size={15} /> : null}
            </View>
            <Text style={type.tiny} numberOfLines={1}>{[timeAgo(post.time), genres.join(' · ')].filter(Boolean).join(' · ')}</Text>
          </View>
        </Pressable>
        <Pressable onPress={() => openPostMenu(post, me, onRemoved)} accessibilityRole="button" accessibilityLabel={`More options for ${post.title}`} style={styles.more} hitSlop={4}>
          <Icon name="more-horizontal" size={20} color={colors.text2} />
        </Pressable>
      </View>

      <Pressable onPress={open} accessibilityRole="button" accessibilityLabel={`Open ${post.title}`}>
        <Artwork seed={post.id + post.title} image={post.author?.banner} height={190} style={styles.art}>
          <View style={styles.artInner}>
            <Text style={styles.artTitle} numberOfLines={2}>{post.title}</Text>
          </View>
          <View style={styles.playSpot}><PlayButton post={post} /></View>
        </Artwork>
      </Pressable>

      <Pressable onPress={open} style={styles.body} accessibilityRole="button" accessibilityLabel={`Open ${post.title}`}>
        <Text style={[type.heading, { fontSize: 17, fontFamily: fonts.w400 }]} numberOfLines={1}>{post.title}</Text>
        <FeatLine features={post.features} />
      </Pressable>

      <View style={styles.actions}>
        <LikeButton post={post} />
        <Pressable onPress={open} style={({ pressed }) => [styles.action, pressed && { opacity: 0.6 }]} accessibilityRole="button" accessibilityLabel={`Comments, ${post.totalComments || 0}`}>
          <Icon name="message-circle" size={20} color={colors.text2} />
          <Text style={styles.actionText}>{count(post.totalComments || 0)}</Text>
        </Pressable>
        <Pressable onPress={() => sharePost(post)} style={({ pressed }) => [styles.action, pressed && { opacity: 0.6 }]} accessibilityRole="button" accessibilityLabel="Share">
          <Icon name="share" size={19} color={colors.text2} />
        </Pressable>
        <View style={{ flex: 1 }} />
        {forSale ? <Chip label="For sale" tone="accent" /> : null}
        {!forSale && post.freeDownload ? <Chip label="Free download" tone="accent" /> : null}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, overflow: 'hidden' },
  head: { flexDirection: 'row', alignItems: 'center', paddingLeft: space[3], paddingRight: 4, paddingTop: space[3], paddingBottom: 10 },
  who: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 44 },
  more: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
  art: { marginHorizontal: space[3] },
  artInner: { flex: 1, justifyContent: 'flex-end', padding: 14, paddingRight: 80 },
  artTitle: { color: 'rgba(255,255,255,0.92)', fontSize: 22, fontWeight: '800', letterSpacing: -0.4, fontFamily: fonts.w800 },
  playSpot: { position: 'absolute', right: 12, bottom: 12 },
  body: { paddingHorizontal: space[3], paddingTop: space[3], gap: 2 },
  feat: { fontSize: 13, color: colors.accentText, fontFamily: fonts.w400 },
  actions: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 4, paddingBottom: 6, paddingTop: 2, paddingRight: space[3] },
  action: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 44, paddingHorizontal: 10 },
  actionText: { color: colors.text2, fontSize: 13, fontWeight: '500', fontFamily: fonts.w500 },
  play: { backgroundColor: colors.text, alignItems: 'center', justifyContent: 'center', shadowColor: '#000', shadowOpacity: 0.35, shadowRadius: 10, shadowOffset: { width: 0, height: 4 }, elevation: 4 },
});

/** A compact row: rank or artwork, title, artist, play */
export function TrackRow({ post, rank, right }) {
  const audio = useAudio();
  const playing = audio.isCurrent(post) && audio.playing;
  return (
    <Pressable
      onPress={() => router.push(`/post/${post.id}`)}
      accessibilityRole="button"
      accessibilityLabel={`${post.title} by ${post.author?.userName}`}
      style={({ pressed }) => [rowStyles.row, pressed && { opacity: 0.7 }]}
    >
      {rank ? <Text style={rowStyles.rank}>{rank}</Text> : null}
      <Artwork seed={post.id + post.title} image={post.author?.banner} size={50} rounded={8} />
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text style={type.bodyStrong} numberOfLines={1}>{post.title}</Text>
        <Text style={type.small} numberOfLines={1}>
          {post.author?.userName}{post.features?.length ? <Text style={{ color: colors.accentText }}> feat. {post.features.map((f) => `@${f}`).join(', ')}</Text> : null}
        </Text>
      </View>
      {right}
      <Pressable
        onPress={() => audio.play(post)}
        accessibilityRole="button"
        accessibilityLabel={playing ? `Pause ${post.title}` : `Play ${post.title}`}
        style={rowStyles.play}
        hitSlop={4}
      >
        <Icon name={playing ? 'pause' : 'play'} size={18} color={colors.text} style={playing ? null : { marginLeft: 2 }} />
      </Pressable>
    </Pressable>
  );
}

const rowStyles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 64, paddingVertical: 6 },
  rank: { width: 22, textAlign: 'center', color: colors.muted, fontSize: 16, fontWeight: '700', fontFamily: fonts.w700 },
  play: { width: 44, height: 44, borderRadius: 22, borderWidth: 1, borderColor: colors.borderStrong, alignItems: 'center', justifyContent: 'center' },
});
