// A profile: yours (Profile tab) or someone else's (/profile/[username]).
import React, { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, Linking, Pressable, RefreshControl, Share, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Image } from 'expo-image';
import { LinearGradient } from 'expo-linear-gradient';
import * as DocumentPicker from 'expo-document-picker';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Artwork, Avatar, Button, Card, EmptyState, Field, Icon, IconButton, Loading, Notice, Segmented, realImage } from './ui/kit';
import PostCard from './PostCard';
import { FollowButton, PlusMark } from './People';
import { TimeoutNotice } from './Chrome';
import { confirmBlock, doUnblock, showActions, showReport } from './Sheets';
import { colors, radius, space, type, fonts } from '../theme';
import { useAudio } from '../contexts/AudioContext';
import { createDemo, deleteDemo, demoTrack, getDemos, getPostsByUser, getPostsFeaturing, getRelationship, getUser } from '../services/content';
import { directChatWith } from '../services/chats';
import { refreshMe, useBlocked, useSession } from '../services/session';
import { WEBSITE_URL, errorMessage } from '../services/api';
import { count } from '../utils/format';
import usePaged from '../utils/usePaged';
import useRefreshOnFocus from '../utils/useRefreshOnFocus';

const TABS = [
  { value: 'posts', label: 'Posts' },
  { value: 'featured', label: 'Featured on' },
  { value: 'demos', label: 'Demos' },
  { value: 'about', label: 'About' },
];

export default function ProfileView({ userName, isMe }) {
  const insets = useSafeAreaInsets();
  const { user: me } = useSession();
  const blocked = useBlocked();
  const youBlocked = !isMe && blocked.has(userName);
  const [user, setUser] = useState(null);
  const [rel, setRel] = useState(null);
  const [status, setStatus] = useState('loading');
  const [error, setError] = useState(null);
  const [tab, setTab] = useState('posts');
  const [refreshing, setRefreshing] = useState(false);

  const loadProfile = () => Promise.all([getUser(userName), getRelationship(userName).catch(() => null)])
    .then(([u, r]) => {
      setUser(u);
      setRel(r);
      setStatus('ready');
    })
    .catch((err) => {
      setError(err.response?.status === 404 ? "This account doesn't exist, or was deleted." : errorMessage(err));
      setStatus('error');
    });

  useEffect(() => {
    loadProfile();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userName]);

  const posts = usePaged((page) => getPostsByUser(userName, page, 10), [userName], { enabled: tab === 'posts' && !youBlocked });
  const featured = usePaged((page) => getPostsFeaturing(userName, page, 10), [userName], { enabled: tab === 'featured' && !youBlocked });
  const active = tab === 'featured' ? featured : posts;

  // Back from editing, posting or a post: show changes
  useRefreshOnFocus(() => {
    loadProfile();
    if (tab === 'posts' || tab === 'featured') active.refresh();
  });

  const refresh = async () => {
    setRefreshing(true);
    await Promise.all([loadProfile(), (tab === 'posts' || tab === 'featured') ? active.refresh() : null]);
    if (isMe) refreshMe().catch(() => {});
    setRefreshing(false);
  };

  if (status === 'loading') return <Loading />;
  if (status === 'error') {
    return (
      <View style={{ flex: 1, paddingTop: insets.top }}>
        {!isMe ? <IconButton icon="chevron-left" label="Back" plain iconSize={26} onPress={goBack} style={{ marginLeft: 6 }} /> : null}
        <EmptyState icon="user-x" title="Couldn't open this profile" text={error} action={<Button title="Try again" variant="secondary" onPress={() => { setStatus('loading'); loadProfile(); }} />} />
      </View>
    );
  }

  const followers = rel?.followersCount ?? user.followersCount ?? 0;
  const following = rel?.followingCount ?? user.followingCount ?? 0;
  const listTab = tab === 'posts' || tab === 'featured';
  const data = youBlocked || !listTab ? [] : active.items.filter((p) => !blocked.has(p.author?.userName));

  const header = (
    <View>
      <ProfileHeader
        user={user}
        isMe={isMe}
        me={me}
        rel={rel}
        followers={followers}
        following={following}
        youBlocked={youBlocked}
        topInset={insets.top}
        onFollowChange={(now) => setRel((r) => ({ ...(r || {}), isFollowing: now, followersCount: Math.max(0, followers + (now ? 1 : -1)) }))}
        onBlockChange={() => { loadProfile(); }}
      />
      {youBlocked ? (
        <Card style={{ marginHorizontal: space[4], marginTop: space[4], gap: 6 }}>
          <Text style={type.heading}>You blocked @{user.userName}</Text>
          <Text style={type.body}>
            You won't see their posts, comments or messages, and they can't follow you, message you or comment on your posts. Unblock them to see their posts again.
          </Text>
        </Card>
      ) : (
        <Segmented options={TABS} value={tab} onChange={setTab} style={{ marginHorizontal: space[4], marginTop: space[4], marginBottom: space[3] }} />
      )}
      {!youBlocked && tab === 'demos' ? <Demos user={user} isMe={isMe} /> : null}
      {!youBlocked && tab === 'about' ? <About user={user} /> : null}
    </View>
  );

  return (
    <View style={{ flex: 1 }}>
      <FlatList
        data={data}
        keyExtractor={(p) => p.id}
        renderItem={({ item }) => (
          <View style={{ paddingHorizontal: space[4] }}>
            <PostCard post={item} onRemoved={() => active.remove((p) => p.id === item.id)} />
          </View>
        )}
        ItemSeparatorComponent={() => <View style={{ height: 14 }} />}
        ListHeaderComponent={header}
        ListEmptyComponent={youBlocked || !listTab ? null
          : active.status === 'loading' ? <ActivityIndicator color={colors.accent} style={{ marginTop: 30 }} />
            : active.status === 'error' ? <EmptyState icon="wifi-off" title="Couldn't load posts" text={active.error} action={<Button title="Try again" variant="secondary" onPress={active.retry} />} />
              : tab === 'posts' ? (
                <EmptyState
                  title={isMe ? 'Share your first track' : 'No posts yet'}
                  text={isMe ? 'Post a song, beat or loop and invite artists to feature on it.' : `@${user.userName} hasn't posted anything yet.`}
                  action={isMe ? <Button title="Create a post" icon="plus" onPress={() => router.push('/create-post')} /> : null}
                />
              ) : (
                <EmptyState icon="users" title="Not featured yet" text={isMe ? "Tracks you're featured on show here once you approve the request." : `@${user.userName} isn't featured on any tracks yet.`} />
              )}
        ListFooterComponent={active.loadingMore ? <ActivityIndicator color={colors.accent} style={{ marginVertical: 20 }} /> : <View style={{ height: space[8] }} />}
        onEndReached={listTab && !youBlocked ? active.loadMore : undefined}
        onEndReachedThreshold={0.5}
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={colors.accent} progressViewOffset={insets.top} />}
      />
      {/* Back is pinned over the list, so the way out is always on screen however far you scroll */}
      {!isMe ? (
        <View style={[styles.bannerBar, { top: insets.top + 4 }]} pointerEvents="box-none">
          <IconButton icon="chevron-left" label="Back" onPress={goBack} style={styles.onBanner} iconSize={24} />
        </View>
      ) : null}
    </View>
  );
}

/** Back to wherever you came from, or the feed if the profile was opened from a link */
function goBack() {
  if (router.canGoBack()) router.back();
  else router.replace('/feed');
}

function ProfileHeader({ user, isMe, me, rel, followers, following, youBlocked, topInset, onFollowChange, onBlockChange }) {
  const [opening, setOpening] = useState(false);
  const name = user.userName;
  const plus = user.role === 'USERPLUS';
  const profileUrl = `${WEBSITE_URL}/profile/${encodeURIComponent(name)}`;

  const message = async () => {
    setOpening(true);
    try {
      const id = await directChatWith(me.userName, name);
      router.push(`/chat/${encodeURIComponent(id)}`);
    } catch (err) {
      Alert.alert("Couldn't open a chat", errorMessage(err));
    } finally {
      setOpening(false);
    }
  };

  const menu = () => {
    const actions = [{ label: 'Share profile', icon: 'share', onPress: () => Share.share({ message: profileUrl, url: profileUrl }).catch(() => {}) }];
    if (!isMe) {
      actions.push({ label: 'Report profile', icon: 'flag', onPress: () => showReport({ type: 'PROFILE', targetId: name, subject: `@${name}'s profile` }) });
      actions.push(youBlocked
        ? { label: `Unblock @${name}`, icon: 'slash', onPress: () => doUnblock(name, onBlockChange) }
        : { label: `Block @${name}`, icon: 'slash', danger: true, onPress: () => confirmBlock(name, onBlockChange) });
    }
    showActions({ title: `@${name}`, actions });
  };

  return (
    <View>
      <View style={[styles.banner, { height: 130 + topInset }]}>
        {realImage(user.banner) ? (
          <Image source={{ uri: user.banner }} style={StyleSheet.absoluteFill} contentFit="cover" accessibilityIgnoresInvertColors />
        ) : (
          <Artwork seed={name} style={StyleSheet.absoluteFill} rounded={0} />
        )}
        {/* Settings sits on your banner and scrolls away with it */}
        {isMe ? (
          <View style={[styles.bannerBar, { top: topInset + 4, justifyContent: 'flex-end' }]}>
            <IconButton icon="settings" label="Settings" onPress={() => router.push('/settings')} style={styles.onBanner} />
          </View>
        ) : null}
      </View>
      <View style={[{ paddingHorizontal: space[4] }, plus && styles.plusHero]}>
        {/* Plus members get the website's purple-to-blue wash behind their header */}
        {plus ? (
          <LinearGradient
            colors={['rgba(151,77,158,0.22)', 'rgba(84,145,205,0.16)']}
            start={{ x: 0, y: 0 }}
            end={{ x: 1, y: 1 }}
            style={StyleSheet.absoluteFill}
            pointerEvents="none"
          />
        ) : null}
        <Avatar uri={user.profilePic} name={name} size={88} style={styles.avatar} />
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8, marginTop: 8 }}>
          <Text style={[type.title, { flexShrink: 1 }]} accessibilityRole="header" numberOfLines={1}>{name}</Text>
          {plus ? <PlusMark size={26} /> : null}
        </View>
        {user.location ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 4, marginTop: 2 }}>
            <Icon name="map-pin" size={13} color={colors.muted} />
            <Text style={type.small}>{user.location}</Text>
          </View>
        ) : null}
        {user.bio ? <Text style={[type.body, { marginTop: 6 }]}>{user.bio}</Text> : null}
        {rel?.isFollowedBy && !isMe ? <Text style={[type.tiny, { marginTop: 6 }]}>Follows you</Text> : null}

        <View style={styles.stats}>
          <Stat value={user.posts?.length || 0} label="Posts" />
          <Stat value={followers} label="Followers" onPress={() => router.push(`/people/${encodeURIComponent(name)}?type=followers`)} />
          <Stat value={following} label="Following" onPress={() => router.push(`/people/${encodeURIComponent(name)}?type=following`)} />
        </View>

        <View style={styles.actions}>
          {isMe ? (
            <>
              <Button title="Edit profile" variant="secondary" onPress={() => router.push('/edit-profile')} style={{ flex: 1 }} />
              <Button title="Share" variant="secondary" icon="share" onPress={menu} style={{ flex: 1 }} />
            </>
          ) : youBlocked ? (
            <>
              <Button title="Unblock" variant="secondary" onPress={() => doUnblock(name, onBlockChange)} style={{ flex: 1 }} />
              <IconButton icon="more-horizontal" label={`More options for ${name}`} onPress={menu} style={{ borderRadius: radius.md }} />
            </>
          ) : (
            <>
              <FollowButton userName={name} following={Boolean(rel?.isFollowing)} onChange={onFollowChange} size="md" style={{ flex: 1 }} />
              <Button title="Message" variant="secondary" onPress={message} loading={opening} style={{ flex: 1 }} />
              <IconButton icon="more-horizontal" label={`More options for ${name}`} onPress={menu} style={{ borderRadius: radius.md }} />
            </>
          )}
        </View>
        {isMe ? <TimeoutNotice style={{ marginTop: space[3] }} /> : null}
      </View>
    </View>
  );
}

function Stat({ value, label, onPress }) {
  return (
    <Pressable onPress={onPress} disabled={!onPress} accessibilityRole={onPress ? 'button' : 'text'} accessibilityLabel={`${value} ${label}`} style={styles.stat}>
      <Text style={styles.statValue}>{count(value)}</Text>
      <Text style={type.tiny}>{label}</Text>
    </Pressable>
  );
}

function Demos({ user, isMe }) {
  const audio = useAudio();
  const [demos, setDemos] = useState(() => (user.demo?.length || isMe ? null : []));
  const [title, setTitle] = useState('');
  const [file, setFile] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const limit = user.role === 'USERPLUS' ? 6 : 3;

  const load = () => getDemos(user.id).then(setDemos).catch(() => setDemos([]));
  useEffect(() => {
    if (user.demo?.length || isMe) load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user.id]);

  const pick = async () => {
    const result = await DocumentPicker.getDocumentAsync({ type: ['audio/mpeg', 'audio/mp3', 'audio/wav', 'audio/x-wav', 'audio/mp4', 'audio/aac'], copyToCacheDirectory: true });
    if (!result.canceled && result.assets?.[0]) {
      setFile(result.assets[0]);
      if (!title) setTitle((result.assets[0].name || '').replace(/\.[^.]+$/, ''));
    }
  };

  const upload = async () => {
    if (!title.trim()) { setError('Give your demo a title.'); return; }
    if (!file) { setError('Pick an audio file.'); return; }
    setBusy(true);
    setError(null);
    try {
      await createDemo(title, file);
      setTitle('');
      setFile(null);
      await load();
      refreshMe().catch(() => {});
    } catch (err) {
      setError(errorMessage(err, "Couldn't upload the demo. Try again."));
    } finally {
      setBusy(false);
    }
  };

  const remove = (demo) => Alert.alert(`Delete "${demo.title}"?`, "It's removed from your profile.", [
    { text: 'Cancel', style: 'cancel' },
    {
      text: 'Delete',
      style: 'destructive',
      onPress: async () => {
        try {
          await deleteDemo(demo.id);
          setDemos((d) => d.filter((x) => x.id !== demo.id));
        } catch (err) {
          Alert.alert("Couldn't delete", errorMessage(err));
        }
      },
    },
  ]);

  if (!demos) return <ActivityIndicator color={colors.accent} style={{ marginTop: 20 }} />;

  return (
    <View style={{ paddingHorizontal: space[4], gap: 10 }}>
      {demos.length === 0 && !isMe ? <EmptyState icon="mic" title="No demos" text={`@${user.userName} hasn't added any demos.`} /> : null}
      {demos.map((demo) => {
        const track = demoTrack(demo, user.userName);
        const playing = audio.isCurrent(track) && audio.playing;
        return (
          <View key={demo.id} style={styles.demo}>
            <Pressable onPress={() => audio.play(track)} accessibilityRole="button" accessibilityLabel={playing ? `Pause ${demo.title}` : `Play ${demo.title}`} style={styles.demoPlay}>
              <Icon name={playing ? 'pause' : 'play'} size={18} color={colors.bg} style={playing ? null : { marginLeft: 2 }} />
            </Pressable>
            <Text style={[type.bodyStrong, { flex: 1 }]} numberOfLines={1}>{demo.title}</Text>
            {isMe ? <IconButton icon="trash-2" label={`Delete ${demo.title}`} plain color={colors.muted} onPress={() => remove(demo)} /> : null}
          </View>
        );
      })}
      {isMe ? (
        demos.length >= limit ? (
          <Notice icon="info">
            {user.role === 'USERPLUS' ? `You have the most demos you can add (${limit}).` : `Free accounts can add ${limit} demos. Plus lets you add 6.`}
          </Notice>
        ) : (
          <Card style={{ gap: 10 }}>
            <Text style={type.heading}>Add a demo</Text>
            <Text style={type.small}>A short clip on your profile that shows what you do. {demos.length} of {limit} used.</Text>
            <Field label="Title" value={title} onChangeText={setTitle} maxLength={60} placeholder="e.g. Hook ideas" />
            <Button title={file ? file.name : 'Choose an audio file'} variant="secondary" icon="music" onPress={pick} />
            {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
            <Button title="Upload demo" onPress={upload} loading={busy} />
          </Card>
        )
      ) : null}
    </View>
  );
}

function About({ user }) {
  const links = (user.socialMedia || []).filter(Boolean);
  const nothing = !user.about && !user.location && links.length === 0;
  return (
    <View style={{ paddingHorizontal: space[4], gap: 12 }}>
      {nothing ? <EmptyState icon="info" title="Nothing here yet" text={`@${user.userName} hasn't written an about section.`} /> : null}
      {user.about ? <Card><Text style={type.body}>{user.about}</Text></Card> : null}
      {links.length ? (
        <Card padded={false}>
          {links.map((url, i) => (
            <Pressable
              key={url}
              onPress={() => Linking.openURL(/^https?:\/\//.test(url) ? url : `https://${url}`).catch(() => {})}
              accessibilityRole="link"
              style={[styles.link, i > 0 && { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border }]}
            >
              <Icon name="link" size={16} color={colors.accentText} />
              <Text style={[type.body, { color: colors.accentText, flex: 1 }]} numberOfLines={1}>{url.replace(/^https?:\/\/(www\.)?/, '')}</Text>
            </Pressable>
          ))}
        </Card>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  banner: { overflow: 'hidden', backgroundColor: colors.surface2 },
  bannerBar: { position: 'absolute', left: 12, right: 12, flexDirection: 'row', justifyContent: 'space-between' },
  onBanner: { backgroundColor: 'rgba(14,15,19,0.7)', borderColor: 'transparent' },
  avatar: { marginTop: -44, borderWidth: 4, borderColor: colors.bg, width: 96, height: 96, borderRadius: 48 },
  stats: { flexDirection: 'row', marginTop: space[4], paddingVertical: 10, borderTopWidth: StyleSheet.hairlineWidth, borderBottomWidth: StyleSheet.hairlineWidth, borderColor: colors.border },
  stat: { flex: 1, alignItems: 'center', gap: 2, minHeight: 44, justifyContent: 'center' },
  statValue: { color: colors.text, fontSize: 18, fontWeight: '700', fontFamily: fonts.w700 },
  actions: { flexDirection: 'row', gap: 8, marginTop: space[4] },
  plusHero: { paddingBottom: space[4], borderBottomWidth: 1, borderBottomColor: 'rgba(143,126,245,0.28)' },
  demo: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 10, backgroundColor: colors.surface, borderRadius: radius.md, borderWidth: 1, borderColor: colors.border },
  demoPlay: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.text, alignItems: 'center', justifyContent: 'center' },
  link: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 48, paddingHorizontal: space[4] },
});
