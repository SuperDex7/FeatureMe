import React, { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, KeyboardAvoidingView, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { router, useLocalSearchParams } from 'expo-router';
import * as FileSystem from 'expo-file-system/legacy';
import * as Sharing from 'expo-sharing';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Screen } from '../../components/Chrome';
import { Artwork, Avatar, Button, Card, Chip, EmptyState, Icon, IconButton, Loading, Notice, ScreenHeader } from '../../components/ui/kit';
import { FeatLine, LikeButton, PlayButton, openPostMenu, sharePost, useBuyMode } from '../../components/PostCard';
import { PlusMark } from '../../components/People';
import { confirmBlock, showActions, showReport } from '../../components/Sheets';
import { colors, radius, space, type, fonts } from '../../theme';
import api, { API_BASE_URL, errorMessage, getToken } from '../../services/api';
import { addComment, checkLiked, deleteComment, formatCents, getComments, getListing, getPost, trackDownload } from '../../services/content';
import { buyInApp, getInAppPrices, getLicensedFile, getOwnership, openWebCheckout } from '../../services/buying';
import { timedOutUntil, useBlocked, useSession } from '../../services/session';
import { count, timeAgo } from '../../utils/format';
import usePaged from '../../utils/usePaged';

export default function PostScreen() {
  const { id } = useLocalSearchParams();
  const postId = String(id || '');
  const insets = useSafeAreaInsets();
  const { user: me } = useSession();
  const blocked = useBlocked();
  const [post, setPost] = useState(null);
  const [status, setStatus] = useState('loading');
  const [error, setError] = useState(null);
  const comments = usePaged((page) => getComments(postId, page, 20), [postId]);
  const listRef = useRef(null);

  const load = () => getPost(postId)
    .then((p) => {
      setPost(p);
      setStatus('ready');
      checkLiked(p);
    })
    .catch((err) => {
      setError(err.response?.status === 404 ? 'This post was deleted, or the link is wrong.' : errorMessage(err));
      setStatus('error');
    });

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [postId]);

  if (status === 'loading') return <Screen><ScreenHeader title="" border={false} /><Loading /></Screen>;
  if (status === 'error') {
    return (
      <Screen>
        <ScreenHeader title="Track" />
        <EmptyState icon="music" title="Couldn't open this track" text={error} action={<Button title="Try again" variant="secondary" onPress={() => { setStatus('loading'); load(); }} />} />
      </Screen>
    );
  }

  const author = post.author || {};
  const isOwner = me?.userName === author.userName;
  const authorBlocked = blocked.has(author.userName);
  const visible = comments.items.filter((c) => !blocked.has(c.userName));

  return (
    <Screen player={false}>
      <ScreenHeader
        title={post.title}
        subtitle={author.userName}
        right={<IconButton icon="more-horizontal" label="More options" plain onPress={() => openPostMenu(post, me, () => router.back())} />}
      />
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined} keyboardVerticalOffset={insets.top + 52}>
        <FlatList
          ref={listRef}
          data={authorBlocked ? [] : visible}
          keyExtractor={(c) => c.id}
          renderItem={({ item }) => (
            <Comment comment={item} me={me} postAuthor={author.userName} onDeleted={() => {
              comments.remove((c) => c.id === item.id);
              setPost((p) => ({ ...p, totalComments: Math.max(0, (p.totalComments || 1) - 1) }));
            }} />
          )}
          ListHeaderComponent={<Details post={post} isOwner={isOwner} me={me} authorBlocked={authorBlocked} commentCount={post.totalComments ?? visible.length} />}
          ListEmptyComponent={authorBlocked ? null : comments.status === 'loading' ? <ActivityIndicator color={colors.accent} style={{ marginTop: 20 }} />
            : <Text style={[type.small, { paddingHorizontal: space[4], paddingVertical: space[4] }]}>No comments yet. Say something nice.</Text>}
          ListFooterComponent={comments.loadingMore ? <ActivityIndicator color={colors.accent} style={{ margin: 16 }} /> : <View style={{ height: 16 }} />}
          onEndReached={comments.loadMore}
          keyboardShouldPersistTaps="handled"
          keyboardDismissMode="interactive"
        />
        {!authorBlocked ? (
          <Composer
            postId={post.id}
            me={me}
            bottom={insets.bottom}
            onPosted={async () => {
              setPost((p) => ({ ...p, totalComments: (p.totalComments || 0) + 1 }));
              await comments.refresh();
              listRef.current?.scrollToOffset({ offset: 0, animated: true });
            }}
          />
        ) : null}
      </KeyboardAvoidingView>
    </Screen>
  );
}

function Details({ post, isOwner, me, authorBlocked, commentCount }) {
  const author = post.author || {};
  const buyMode = useBuyMode();
  return (
    <View style={{ paddingHorizontal: space[4], paddingTop: space[3], gap: space[4] }}>
      <Artwork seed={post.id + post.title} image={post.author?.banner} height={260} rounded={radius.lg}>
        <View style={{ flex: 1, justifyContent: 'flex-end', padding: 16, paddingRight: 90 }}>
          <Text style={styles.artTitle} numberOfLines={3}>{post.title}</Text>
        </View>
        <View style={{ position: 'absolute', right: 16, bottom: 16 }}><PlayButton post={post} size={64} /></View>
      </Artwork>

      <View style={{ gap: 4 }}>
        <Text style={type.title} accessibilityRole="header">{post.title}</Text>
        <Pressable onPress={() => router.push(`/profile/${encodeURIComponent(author.userName)}`)} accessibilityRole="link" style={styles.by}>
          <Avatar uri={author.profilePic} name={author.userName} size={28} />
          <Text style={type.bodyStrong}>{author.userName}</Text>
          {author.role === 'USERPLUS' ? <PlusMark /> : null}
          <Text style={type.small}>· {timeAgo(post.time)}</Text>
        </Pressable>
        <FeatLine features={post.features} style={{ fontSize: 14, fontFamily: fonts.w400 }} />
      </View>

      {authorBlocked ? (
        <Notice icon="slash">You blocked @{author.userName}. Unblock them from their profile to like or comment.</Notice>
      ) : null}

      <View style={styles.statsRow}>
        <LikeButton post={post} />
        <View style={styles.stat}><Icon name="message-circle" size={19} color={colors.text2} /><Text style={styles.statText}>{count(commentCount)}</Text></View>
        <View style={styles.stat}><Icon name="headphones" size={19} color={colors.text2} /><Text style={styles.statText}>{count(post.totalViews || 0)}</Text></View>
        <View style={{ flex: 1 }} />
        <IconButton icon="share" label="Share" plain onPress={() => sharePost(post)} color={colors.text2} />
      </View>

      {post.description ? <Text style={type.body}>{post.description}</Text> : null}

      {post.genre?.length ? (
        <View style={styles.tags}>
          {post.genre.map((g) => <Chip key={g} label={g} />)}
        </View>
      ) : null}

      {isOwner && post.pendingFeatures?.length ? (
        <Notice icon="clock">Waiting for {post.pendingFeatures.map((u) => `@${u}`).join(', ')} to approve being featured.</Notice>
      ) : null}

      {post.freeDownload ? <DownloadButton post={post} /> : null}

      {post.saleStatus ? <BuySection post={post} isOwner={isOwner} buyMode={buyMode} /> : null}

      {isOwner ? <Insights post={post} isPlus={me?.role === 'USERPLUS'} /> : null}

      <Text style={[type.heading, { marginTop: 4 }]} accessibilityRole="header">Comments</Text>
    </View>
  );
}

function DownloadButton({ post }) {
  const [busy, setBusy] = useState(false);
  const download = async () => {
    setBusy(true);
    try {
      const ext = /\.wav(\?|$)/i.test(post.music) ? 'wav' : 'mp3';
      const safe = `${post.title} - ${post.author?.userName || 'FeatureMe'}`.replace(/[^\w\s.-]/g, '').trim() || 'track';
      const target = `${FileSystem.cacheDirectory}${safe}.${ext}`;
      const result = await FileSystem.downloadAsync(post.music, target);
      if (result.status !== 200) throw new Error('Download failed');
      trackDownload(post.id);
      if (await Sharing.isAvailableAsync()) await Sharing.shareAsync(result.uri, { dialogTitle: post.title });
      else Alert.alert('Downloaded', 'The track was saved.');
    } catch {
      Alert.alert("Couldn't download", 'Check your connection and try again.');
    } finally {
      setBusy(false);
    }
  };
  return <Button title="Free download" icon="download" variant="secondary" onPress={download} loading={busy} />;
}

/**
 * Licences on sale. On iPhone, leases are bought with Apple in-app purchase; on the US App Store
 * there's also a link to buy on featureme.co (see services/buying.js).
 */
function BuySection({ post, isOwner, buyMode }) {
  const { user: me } = useSession();
  const [listing, setListing] = useState(null);
  const [failed, setFailed] = useState(false);
  const [appPrices, setAppPrices] = useState(buyMode.inApp && !isOwner ? null : {});
  const [owned, setOwned] = useState(null);
  const [busyTier, setBusyTier] = useState(null);
  const [message, setMessage] = useState(null);

  // Bumped after a purchase to load the listing and what you own again
  const [version, setVersion] = useState(0);
  // Where the app can't sell, only licences you already own are shown
  const selling = buyMode.inApp || buyMode.webLink;
  useEffect(() => {
    if (selling) getListing(post.id).then(setListing).catch(() => setFailed(true));
    if (!isOwner) getOwnership(post.id).then(setOwned).catch(() => setOwned(null));
  }, [post.id, isOwner, selling, version]);
  useEffect(() => {
    if (buyMode.inApp && !isOwner) getInAppPrices(post.id).then(setAppPrices).catch(() => setAppPrices({}));
  }, [post.id, isOwner, buyMode.inApp]);

  const buy = async (tier) => {
    setBusyTier(tier.tier);
    setMessage(null);
    try {
      const result = await buyInApp(post.id, tier.tier);
      if (result?.success) {
        setMessage({ tone: 'info', text: `The ${tier.name} is yours. Your files are below.` });
        setVersion((v) => v + 1);
      } else if (result?.pending) {
        setMessage({ tone: 'warning', text: 'Your purchase is waiting for approval. The licence is yours once it goes through.' });
      }
    } catch (err) {
      Alert.alert("Couldn't buy this licence", errorMessage(err, err?.message || 'Try again in a moment.'));
    } finally {
      setBusyTier(null);
    }
  };

  const ownedTiers = new Set(owned?.tiers || []);
  const ownedCard = ownedTiers.size ? <OwnedLicence post={post} files={owned.files || []} tiers={[...ownedTiers]} /> : null;

  if (!selling) return ownedCard;
  if (post.saleStatus === 'SOLD_EXCLUSIVE') {
    return (
      <>
        {ownedCard}
        <Card style={{ gap: 4 }}>
          <Text style={type.heading}>Sold exclusively</Text>
          <Text style={type.small}>Someone bought the exclusive rights, so licences aren't on sale any more.</Text>
        </Card>
      </>
    );
  }
  if (failed) return ownedCard;
  if (!listing || appPrices === null) return <ActivityIndicator color={colors.accent} />;
  // Without the website link, only what can be bought in the app is shown (never website prices)
  const tiers = (listing.tiers || []).filter((t) => buyMode.webLink || isOwner || appPrices[t.tier]);
  if (!tiers.length) return ownedCard;
  const timedOut = Boolean(timedOutUntil(me));
  const anyInApp = tiers.some((t) => appPrices[t.tier]);
  const rank = ['BASIC', 'PREMIUM', 'UNLIMITED', 'EXCLUSIVE'];
  const ownsAtLeast = (tier) => [...ownedTiers].some((o) => rank.indexOf(o) >= rank.indexOf(tier));

  return (
    <>
      {ownedCard}
      <Card style={{ gap: 12 }}>
        <View style={{ flexDirection: 'row', alignItems: 'baseline', justifyContent: 'space-between', gap: 8 }}>
          <Text style={type.heading} accessibilityRole="header">Licences</Text>
          {listing.salesCount > 0 ? <Text style={type.tiny}>{listing.salesCount} sold</Text> : null}
        </View>
        {tiers.map((t) => {
          const inApp = appPrices[t.tier];
          return (
            <View key={t.tier} style={styles.tier}>
              <View style={{ flex: 1, gap: 2 }}>
                <Text style={type.bodyStrong}>{t.name}</Text>
                <Text style={type.tiny}>{(t.files || []).map((f) => (f === 'STEMS' ? 'Stems' : f)).join(' + ')}</Text>
                {buyMode.webLink && inApp ? <Text style={type.tiny}>{formatCents(t.totalCents || t.priceCents)} on featureme.co</Text> : null}
              </View>
              {isOwner ? <Text style={styles.price}>{formatCents(t.priceCents)}</Text>
                : ownsAtLeast(t.tier) ? <Text style={[type.smallStrong, { color: colors.accentText }]}>Owned</Text>
                  : inApp ? (
                    <Button
                      title={inApp.price}
                      size="sm"
                      onPress={() => buy(t)}
                      loading={busyTier === t.tier}
                      disabled={Boolean(busyTier) || timedOut}
                      accessibilityLabel={`Buy the ${t.name} for ${inApp.price}`}
                    />
                  ) : <Text style={styles.price}>{formatCents(t.totalCents || t.priceCents)}</Text>}
            </View>
          );
        })}
        {message ? <Notice tone={message.tone} icon={message.tone === 'warning' ? 'clock' : 'check'}>{message.text}</Notice> : null}
        {listing.exclusiveOnHold && buyMode.webLink ? <Text style={type.tiny}>Someone is checking out the exclusive right now.</Text> : null}
        {isOwner ? (
          <Text style={type.small}>Change prices and see your sales on the FeatureMe website.</Text>
        ) : timedOut ? (
          <Text style={type.small}>You can't buy while you're timed out.</Text>
        ) : (
          <>
            {anyInApp ? <Text style={[type.tiny, { textAlign: 'center' }]}>Paid through the App Store. Licence terms are shown on featureme.co/buyer-terms.</Text> : null}
            {buyMode.webLink ? (
              <>
                <Button
                  title="Buy on featureme.co"
                  icon="external-link"
                  variant={anyInApp ? 'secondary' : 'primary'}
                  onPress={() => openWebCheckout(post.id)}
                  size={anyInApp ? 'md' : 'lg'}
                />
                <Text style={[type.tiny, { textAlign: 'center' }]}>
                  {anyInApp ? 'Prices on the website are lower, and the exclusive is only sold there.' : "You'll finish buying on the FeatureMe website."}
                </Text>
              </>
            ) : null}
          </>
        )}
      </Card>
    </>
  );
}

/** The licence you own for this post: download its files and the licence PDF */
function OwnedLicence({ post, files, tiers }) {
  const [busy, setBusy] = useState(null);
  const names = { BASIC: 'Basic lease', PREMIUM: 'Premium lease', UNLIMITED: 'Unlimited lease', EXCLUSIVE: 'Exclusive' };

  const share = async (uri, title) => {
    if (await Sharing.isAvailableAsync()) await Sharing.shareAsync(uri, { dialogTitle: title });
    else Alert.alert('Downloaded', 'The file was saved.');
  };

  const getFile = async (file) => {
    setBusy(file);
    try {
      const link = await getLicensedFile(post.id, file);
      const safe = (link.fileName || `${post.title}.${file === 'STEMS' ? 'zip' : file.toLowerCase()}`).replace(/[^\w\s.-]/g, '').trim();
      const result = await FileSystem.downloadAsync(link.url, `${FileSystem.cacheDirectory}${safe}`);
      if (result.status !== 200) throw new Error('Download failed');
      await share(result.uri, post.title);
    } catch (err) {
      Alert.alert("Couldn't download", errorMessage(err, 'Check your connection and try again.'));
    } finally {
      setBusy(null);
    }
  };

  const getPdf = async () => {
    setBusy('PDF');
    try {
      const { data } = await api.get('/purchases/mine', { params: { page: 0, size: 50 } });
      const purchase = (data || []).find((p) => p.postId === post.id && p.status === 'PAID');
      if (!purchase) throw new Error('missing');
      const token = await getToken();
      const safe = `${post.title} - licence`.replace(/[^\w\s.-]/g, '').trim() || 'licence';
      const result = await FileSystem.downloadAsync(
        `${API_BASE_URL}/purchases/license/${encodeURIComponent(purchase.purchaseId)}`,
        `${FileSystem.cacheDirectory}${safe}.pdf`,
        { headers: { Authorization: `Bearer ${token}` } },
      );
      if (result.status !== 200) throw new Error('Download failed');
      await share(result.uri, `${post.title} licence`);
    } catch {
      Alert.alert("Couldn't get the licence", 'Check your connection and try again.');
    } finally {
      setBusy(null);
    }
  };

  return (
    <Card style={{ gap: 10 }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
        <Icon name="check-circle" size={18} color={colors.accentText} />
        <Text style={type.heading} accessibilityRole="header">Your licence</Text>
      </View>
      <Text style={type.small}>{tiers.map((t) => names[t] || t).join(', ')}</Text>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
        {files.map((f) => (
          <Button key={f} title={f === 'STEMS' ? 'Stems' : f} icon="download" variant="secondary" size="sm" onPress={() => getFile(f)} loading={busy === f} disabled={Boolean(busy)} />
        ))}
        <Button title="Licence PDF" icon="file-text" variant="secondary" size="sm" onPress={getPdf} loading={busy === 'PDF'} disabled={Boolean(busy)} />
      </View>
    </Card>
  );
}

function Insights({ post, isPlus }) {
  const [listeners, setListeners] = useState(null);
  useEffect(() => {
    if (!isPlus) return;
    api.get(`/posts/views/${encodeURIComponent(post.id)}/paginated`, { params: { page: 0, size: 10 } })
      .then((r) => setListeners(r.data?.content || []))
      .catch(() => setListeners([]));
  }, [post.id, isPlus]);

  return (
    <Card style={{ gap: 12 }}>
      <Text style={type.heading} accessibilityRole="header">Insights</Text>
      <View style={{ flexDirection: 'row' }}>
        <Insight value={post.totalViews || 0} label="Plays" />
        <Insight value={post.totalLikes || 0} label="Likes" />
        <Insight value={post.totalComments || 0} label="Comments" />
        <Insight value={post.totalDownloads || 0} label="Downloads" />
      </View>
      {isPlus ? (
        listeners === null ? <ActivityIndicator color={colors.accent} /> : listeners.length ? (
          <View style={{ gap: 8 }}>
            <Text style={type.label}>Recent listeners</Text>
            {listeners.map((v) => (
              <Pressable key={v.userName} onPress={() => router.push(`/profile/${encodeURIComponent(v.userName)}`)} style={styles.listener} accessibilityRole="link">
                <Avatar uri={v.profilePic} name={v.userName} size={30} />
                <Text style={[type.smallStrong, { flex: 1 }]}>{v.userName}</Text>
                <Text style={type.tiny}>{v.viewCount} {v.viewCount === 1 ? 'play' : 'plays'} · {timeAgo(v.lastView)}</Text>
              </Pressable>
            ))}
          </View>
        ) : <Text style={type.small}>No listeners yet.</Text>
      ) : (
        <Pressable onPress={() => router.push('/subscription')} accessibilityRole="link" style={styles.upsell}>
          <Icon name="bar-chart-2" size={18} color={colors.premium} />
          <Text style={[type.small, { color: colors.premium, flex: 1 }]}>See who's listening with FeatureMe Plus</Text>
          <Icon name="chevron-right" size={18} color={colors.premium} />
        </Pressable>
      )}
    </Card>
  );
}

function Insight({ value, label }) {
  return (
    <View style={{ flex: 1, alignItems: 'center', gap: 2 }}>
      <Text style={{ color: colors.text, fontSize: 18, fontWeight: '700', fontFamily: fonts.w700 }}>{count(value)}</Text>
      <Text style={type.tiny}>{label}</Text>
    </View>
  );
}

function Comment({ comment, me, postAuthor, onDeleted }) {
  const mine = me?.userName === comment.userName;
  const canDelete = mine || me?.userName === postAuthor;
  const menu = () => {
    const actions = [];
    if (canDelete) {
      actions.push({
        label: 'Delete comment',
        icon: 'trash-2',
        danger: true,
        onPress: () => Alert.alert('Delete this comment?', mine ? undefined : `It's removed from your post for everyone.`, [
          { text: 'Cancel', style: 'cancel' },
          {
            text: 'Delete',
            style: 'destructive',
            onPress: async () => {
              try {
                await deleteComment(comment.id);
                onDeleted();
              } catch (err) {
                Alert.alert("Couldn't delete", errorMessage(err));
              }
            },
          },
        ]),
      });
    }
    if (!mine && me) {
      actions.push({ label: 'Report comment', icon: 'flag', onPress: () => showReport({ type: 'COMMENT', targetId: comment.id, subject: `@${comment.userName}'s comment` }) });
      actions.push({ label: `Block @${comment.userName}`, icon: 'slash', danger: true, onPress: () => confirmBlock(comment.userName) });
    }
    if (actions.length) showActions({ title: `@${comment.userName}`, actions });
  };
  return (
    <View style={styles.comment}>
      <Pressable onPress={() => router.push(`/profile/${encodeURIComponent(comment.userName)}`)} accessibilityRole="link" accessibilityLabel={`${comment.userName}'s profile`}>
        <Avatar uri={comment.profilePic} name={comment.userName} size={34} />
      </Pressable>
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text style={type.small}>
          <Text style={type.smallStrong}>{comment.userName}</Text>  {timeAgo(comment.time)}
        </Text>
        <Text style={[type.body, { color: colors.text }]}>{comment.comment}</Text>
      </View>
      {me ? (
        <Pressable onPress={menu} accessibilityRole="button" accessibilityLabel={`Options for ${comment.userName}'s comment`} style={styles.commentMore} hitSlop={4}>
          <Icon name="more-horizontal" size={18} color={colors.muted} />
        </Pressable>
      ) : null}
    </View>
  );
}

function Composer({ postId, me, bottom, onPosted }) {
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const timedOut = timedOutUntil(me);
  const send = async () => {
    const value = text.trim();
    if (!value || busy) return;
    setBusy(true);
    try {
      await addComment(postId, value);
      setText('');
      await onPosted();
    } catch (err) {
      Alert.alert("Couldn't post your comment", errorMessage(err));
    } finally {
      setBusy(false);
    }
  };
  if (timedOut) {
    return <View style={[styles.composer, { paddingBottom: Math.max(bottom, 10) }]}><Text style={type.small}>You can't comment while you're timed out.</Text></View>;
  }
  return (
    <View style={[styles.composer, { paddingBottom: Math.max(bottom, 10) }]}>
      <Avatar uri={me?.profilePic} name={me?.userName} size={34} />
      <TextInput
        value={text}
        onChangeText={setText}
        placeholder="Add a comment"
        placeholderTextColor={colors.muted}
        selectionColor={colors.accent}
        style={styles.input}
        multiline
        maxLength={500}
        accessibilityLabel="Add a comment"
      />
      <Pressable onPress={send} disabled={!text.trim() || busy} accessibilityRole="button" accessibilityLabel="Post comment" style={[styles.send, (!text.trim() || busy) && { opacity: 0.4 }]}>
        {busy ? <ActivityIndicator color={colors.accentInk} size="small" /> : <Icon name="arrow-up" size={18} color={colors.accentInk} />}
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  artTitle: { color: 'rgba(255,255,255,0.92)', fontSize: 28, fontWeight: '800', letterSpacing: -0.5, fontFamily: fonts.display },
  by: { flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 40 },
  statsRow: { flexDirection: 'row', alignItems: 'center', marginHorizontal: -10, borderTopWidth: StyleSheet.hairlineWidth, borderBottomWidth: StyleSheet.hairlineWidth, borderColor: colors.border },
  stat: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 10, minHeight: 44 },
  statText: { color: colors.text2, fontSize: 13, fontWeight: '500', fontFamily: fonts.w500 },
  tags: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  tier: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 12, borderRadius: radius.md, borderWidth: 1, borderColor: colors.borderStrong, backgroundColor: colors.surface2 },
  price: { color: colors.premium, fontSize: 16, fontWeight: '700', fontFamily: fonts.w700 },
  listener: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 40 },
  upsell: { flexDirection: 'row', alignItems: 'center', gap: 10, padding: 12, borderRadius: radius.md, backgroundColor: colors.premiumSoft },
  comment: { flexDirection: 'row', gap: 10, paddingHorizontal: space[4], paddingVertical: 10 },
  commentMore: { width: 36, height: 36, alignItems: 'center', justifyContent: 'center', marginTop: -6 },
  composer: { flexDirection: 'row', alignItems: 'flex-end', gap: 10, paddingHorizontal: space[4], paddingTop: 10, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border, backgroundColor: colors.bar },
  input: { flex: 1, maxHeight: 110, minHeight: 40, paddingHorizontal: 14, paddingTop: 10, paddingBottom: 10, borderRadius: 20, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.borderStrong, color: colors.text, fontSize: 15, fontFamily: fonts.w400 },
  send: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center' },
});
