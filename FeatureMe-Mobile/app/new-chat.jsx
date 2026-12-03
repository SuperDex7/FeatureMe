import React, { useEffect, useState } from 'react';
import { Alert, FlatList, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Screen } from '../components/Chrome';
import { Button, Chip, Field, Icon, Loading, ScreenHeader } from '../components/ui/kit';
import { UserRow } from '../components/People';
import { colors, space, type } from '../theme';
import { errorMessage } from '../services/api';
import { createChat, directChatWith } from '../services/chats';
import { searchPeople } from '../services/content';
import { useBlocked, useSession } from '../services/session';

export default function NewChat() {
  const { user: me } = useSession();
  const blocked = useBlocked();
  const [query, setQuery] = useState('');
  const [found, setFound] = useState({ q: '', items: [] });
  const [picked, setPicked] = useState([]);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);

  const q = query.trim();
  useEffect(() => {
    if (!q) return undefined;
    const t = setTimeout(() => {
      searchPeople(q, 0, 20)
        .then((r) => setFound({ q, items: r.items }))
        .catch(() => setFound({ q, items: [] }));
    }, 300);
    return () => clearTimeout(t);
  }, [q]);
  const searching = Boolean(q) && found.q !== q;
  const results = q && found.q === q ? found.items.filter((u) => u.userName !== me?.userName && !blocked.has(u.userName)) : [];

  const toggle = (u) => setPicked((list) => (list.some((x) => x.userName === u.userName) ? list.filter((x) => x.userName !== u.userName) : [...list, u]));

  const start = async () => {
    if (!picked.length) return;
    setBusy(true);
    try {
      const id = picked.length === 1
        ? await directChatWith(me.userName, picked[0].userName)
        : (await createChat(picked.map((u) => u.userName), name.trim() || [me.userName, ...picked.map((u) => u.userName)].join(', '))).chatRoomId;
      router.replace(`/chat/${encodeURIComponent(id)}`);
    } catch (err) {
      Alert.alert("Couldn't start the conversation", errorMessage(err));
      setBusy(false);
    }
  };

  return (
    <Screen player={false} edges={['top', 'bottom']}>
      <ScreenHeader title="New message" onBack={() => router.back()} />
      <View style={{ padding: space[4], gap: 12 }}>
        <Field placeholder="Search for artists" value={query} onChangeText={setQuery} autoCapitalize="none" autoCorrect={false} autoFocus right={<Icon name="search" size={18} color={colors.muted} />} />
        {picked.length ? (
          <View style={styles.picked}>
            {picked.map((u) => <Chip key={u.userName} label={`@${u.userName}  ✕`} selected onPress={() => toggle(u)} />)}
          </View>
        ) : null}
        {picked.length > 1 ? <Field label="Group name (optional)" value={name} onChangeText={setName} maxLength={60} /> : null}
      </View>
      <FlatList
        style={{ flex: 1 }}
        data={results}
        keyExtractor={(u) => u.userName}
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingHorizontal: space[4] }}
        renderItem={({ item }) => {
          const on = picked.some((x) => x.userName === item.userName);
          return (
            <UserRow
              user={item}
              detail={item.bio}
              onPress={() => toggle(item)}
              right={<Icon name={on ? 'check-circle' : 'circle'} size={22} color={on ? colors.accent : colors.muted} />}
            />
          );
        }}
        ListEmptyComponent={searching ? <Loading style={{ paddingTop: 30 }} /> : (
          <Text style={[type.small, { textAlign: 'center', marginTop: 30 }]}>{query.trim() ? 'No one found.' : 'Search for the people you want to message.'}</Text>
        )}
      />
      <View style={{ padding: space[4] }}>
        <Button title={picked.length > 1 ? `Start group (${picked.length + 1} people)` : 'Start conversation'} onPress={start} disabled={!picked.length} loading={busy} size="lg" />
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  picked: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
});
