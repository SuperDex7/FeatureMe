import React, { useEffect, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Artwork, Button, Chip, EmptyState, Icon, Loading, Segmented } from '../../components/ui/kit';
import { FeatLine, PlayButton, TrackRow } from '../../components/PostCard';
import { FollowButton, UserRow } from '../../components/People';
import { colors, radius, space, type, fonts } from '../../theme';
import api from '../../services/api';
import { getSuggestions, getTrending, searchPeople, searchPosts } from '../../services/content';
import { useBlocked } from '../../services/session';
import { GENRES } from '../../utils/genres';
import usePaged from '../../utils/usePaged';

function useDebounced(value, ms = 350) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return debounced;
}

export default function Discover() {
  const [text, setText] = useState('');
  const [genres, setGenres] = useState([]);
  const [kind, setKind] = useState('tracks');
  const query = useDebounced(text.trim());
  const searching = query.length > 0 || genres.length > 0;

  const toggleGenre = (g) => setGenres((prev) => (prev.includes(g) ? prev.filter((x) => x !== g) : [...prev, g]));

  return (
    <SafeAreaView edges={['top']} style={styles.screen}>
      <View style={styles.top}>
        <Text style={type.display} accessibilityRole="header">Discover</Text>
        <View style={styles.search}>
          <Icon name="search" size={18} color={colors.muted} />
          <TextInput
            value={text}
            onChangeText={setText}
            placeholder="Search artists and tracks"
            placeholderTextColor={colors.muted}
            selectionColor={colors.accent}
            style={styles.searchInput}
            returnKeyType="search"
            autoCapitalize="none"
            autoCorrect={false}
            accessibilityLabel="Search artists and tracks"
            clearButtonMode="while-editing"
          />
          {text ? (
            <Pressable onPress={() => setText('')} accessibilityRole="button" accessibilityLabel="Clear search" hitSlop={8}>
              <Icon name="x-circle" size={18} color={colors.muted} />
            </Pressable>
          ) : null}
        </View>
      </View>
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.genres} style={styles.genreBar} keyboardShouldPersistTaps="handled">
        <Chip label="All" selected={genres.length === 0} onPress={() => setGenres([])} />
        {GENRES.map((g) => <Chip key={g} label={g} selected={genres.includes(g)} onPress={() => toggleGenre(g)} />)}
      </ScrollView>

      {!searching ? <Explore /> : (
        <View style={{ flex: 1 }}>
          {query ? (
            <Segmented
              options={[{ value: 'tracks', label: 'Tracks' }, { value: 'people', label: 'People' }]}
              value={kind}
              onChange={setKind}
              style={{ marginHorizontal: space[4], marginTop: space[3] }}
            />
          ) : null}
          {kind === 'people' && query ? <PeopleResults query={query} /> : <TrackResults query={query} genres={genres} />}
        </View>
      )}
    </SafeAreaView>
  );
}

function TrackResults({ query, genres }) {
  const blocked = useBlocked();
  const list = usePaged((page) => searchPosts({ search: query, genres, page, size: 15 }), [query, genres.join(',')]);
  const posts = list.items.filter((p) => !blocked.has(p.author?.userName));
  return (
    <FlatList
      data={posts}
      keyExtractor={(p) => p.id}
      renderItem={({ item }) => <TrackRow post={item} />}
      contentContainerStyle={{ paddingHorizontal: space[4], paddingTop: space[3], paddingBottom: space[6] }}
      keyboardShouldPersistTaps="handled"
      keyboardDismissMode="on-drag"
      onEndReached={list.loadMore}
      onEndReachedThreshold={0.5}
      ListFooterComponent={list.loadingMore ? <ActivityIndicator color={colors.accent} style={{ marginVertical: 16 }} /> : null}
      ListEmptyComponent={list.status === 'loading' ? <Loading style={{ paddingTop: 40 }} />
        : list.status === 'error' ? <EmptyState icon="wifi-off" title="Search didn't work" text={list.error} action={<Button title="Try again" variant="secondary" onPress={list.retry} />} />
          : <EmptyState icon="search" title="No tracks found" text="Try other words or fewer tags." />}
    />
  );
}

function PeopleResults({ query }) {
  const blocked = useBlocked();
  const list = usePaged((page) => searchPeople(query, page, 20), [query]);
  const people = list.items.filter((u) => !blocked.has(u.userName));
  return (
    <FlatList
      data={people}
      keyExtractor={(u) => u.id || u.userName}
      renderItem={({ item }) => <UserRow user={item} detail={item.bio || `${item.followersCount || 0} followers`} />}
      contentContainerStyle={{ paddingHorizontal: space[4], paddingTop: space[3], paddingBottom: space[6] }}
      keyboardShouldPersistTaps="handled"
      keyboardDismissMode="on-drag"
      onEndReached={list.loadMore}
      ListEmptyComponent={list.status === 'loading' ? <Loading style={{ paddingTop: 40 }} />
        : <EmptyState icon="users" title="No one found" text={`No artists match "${query}".`} />}
    />
  );
}

function Explore() {
  const blocked = useBlocked();
  const [data, setData] = useState({ status: 'loading', spotlight: [], trending: [], people: [] });
  const [refreshing, setRefreshing] = useState(false);

  const load = () => Promise.allSettled([
      api.get('/posts/get/likesdesc/role/USERPLUS', { params: { page: 0, size: 5 } }).then((r) => r.data?.content || []),
      getTrending(0, 10).then((r) => r.items),
      getSuggestions(5),
  ]).then(([spot, trend, people]) => {
    const ok = (r) => (r.status === 'fulfilled' ? r.value : []);
    setData({
      status: trend.status === 'rejected' && spot.status === 'rejected' ? 'error' : 'ready',
      spotlight: ok(spot),
      trending: ok(trend),
      people: ok(people),
    });
  });

  useEffect(() => { load(); }, []);

  if (data.status === 'loading') return <Loading />;
  if (data.status === 'error') {
    return <EmptyState icon="wifi-off" title="Couldn't load Discover" text="Check your connection and try again." action={<Button title="Try again" variant="secondary" onPress={() => { setData((d) => ({ ...d, status: 'loading' })); load(); }} />} />;
  }

  const spotlight = data.spotlight.filter((p) => !blocked.has(p.author?.userName));
  const trending = data.trending.filter((p) => !blocked.has(p.author?.userName));
  const people = data.people.filter((u) => !blocked.has(u.userName));

  return (
    <ScrollView
      contentContainerStyle={{ paddingHorizontal: space[4], paddingTop: space[4], paddingBottom: space[8], gap: 10 }}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={async () => { setRefreshing(true); await load(); setRefreshing(false); }} tintColor={colors.accent} />}
    >
      {spotlight.length ? (
        <>
          <Text style={type.label} accessibilityRole="header">Plus spotlight</Text>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 12 }} style={{ marginHorizontal: -space[4] }}>
            {spotlight.map((post, i) => (
              <Pressable
                key={post.id}
                onPress={() => router.push(`/post/${post.id}`)}
                accessibilityRole="button"
                accessibilityLabel={`${post.title} by ${post.author?.userName}`}
                style={{ marginLeft: i === 0 ? space[4] : 0, marginRight: i === spotlight.length - 1 ? space[4] : 0 }}
              >
                <Artwork seed={post.id + post.title} image={post.author?.banner} style={styles.spot} rounded={radius.lg}>
                  <View style={styles.spotInner}>
                    <Text style={styles.spotTitle} numberOfLines={2}>{post.title}</Text>
                    <Text style={styles.spotBy} numberOfLines={1}>{post.author?.userName}</Text>
                    <FeatLine features={post.features} style={{ color: 'rgba(255,255,255,0.85)' }} />
                  </View>
                  <View style={{ position: 'absolute', right: 12, bottom: 12 }}><PlayButton post={post} size={46} /></View>
                </Artwork>
              </Pressable>
            ))}
          </ScrollView>
        </>
      ) : null}

      <Text style={[type.label, { marginTop: 10 }]} accessibilityRole="header">Trending</Text>
      {trending.length ? trending.map((post, i) => <TrackRow key={post.id} post={post} rank={i + 1} />) : (
        <Text style={type.small}>Nothing's trending yet.</Text>
      )}

      {people.length ? (
        <>
          <Text style={[type.label, { marginTop: 14 }]} accessibilityRole="header">People to follow</Text>
          {people.map((u) => <SuggestedPerson key={u.userName} user={u} />)}
        </>
      ) : null}
    </ScrollView>
  );
}

function SuggestedPerson({ user }) {
  const [following, setFollowing] = useState(false);
  return <UserRow user={user} detail="Suggested for you" right={<FollowButton userName={user.userName} following={following} onChange={setFollowing} />} />;
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  top: { paddingHorizontal: space[4], paddingTop: 6, gap: 12 },
  search: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    minHeight: 46,
    paddingHorizontal: 14,
    borderRadius: 12,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.borderStrong,
  },
  searchInput: { flex: 1, color: colors.text, fontSize: 16, minHeight: 44, fontFamily: fonts.w400 },
  genres: { gap: 8, paddingHorizontal: space[4], paddingTop: 12, paddingBottom: 14 },
  // A divider under the genres, so cards scrolling under them don't look cut off. flexShrink: 0
  // stops iOS squeezing the row (and its padding) once the content below fills the screen
  genreBar: { flexGrow: 0, flexShrink: 0, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  spot: { width: 260, height: 170 },
  spotInner: { flex: 1, justifyContent: 'flex-end', padding: 14, paddingRight: 70 },
  spotTitle: { color: '#fff', fontSize: 20, fontWeight: '800', letterSpacing: -0.3, fontFamily: fonts.w800 },
  spotBy: { color: 'rgba(255,255,255,0.9)', fontSize: 13, fontWeight: '600', marginTop: 2, fontFamily: fonts.w600 },
});
