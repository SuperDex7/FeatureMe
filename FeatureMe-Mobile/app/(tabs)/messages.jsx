import React from 'react';
import { FlatList, Pressable, RefreshControl, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Avatar, Button, EmptyState, IconButton, Loading, realImage } from '../../components/ui/kit';
import { TimeoutNotice } from '../../components/Chrome';
import PushPrompt from '../../components/PushPrompt';
import { colors, space, type } from '../../theme';
import { chatIdOf, chatTitle, getChats, previewText, rememberChats } from '../../services/chats';
import { useBlocked, useSession } from '../../services/session';
import { listTime } from '../../utils/format';
import usePaged from '../../utils/usePaged';
import useProfilePics from '../../utils/useProfilePics';
import useRefreshOnFocus from '../../utils/useRefreshOnFocus';

export default function Messages() {
  const { user: me } = useSession();
  const blocked = useBlocked();
  const list = usePaged(async (page) => {
    const result = await getChats(page, 30);
    rememberChats(result.items);
    return result;
  }, [], { idOf: chatIdOf });

  // Coming back from a chat: show its newest message
  useRefreshOnFocus(list.refresh);

  // 1:1 chats show the other person's picture
  const otherOf = (chat) => {
    const others = (chat.users || []).filter((u) => u !== me?.userName);
    return others.length === 1 ? others[0] : null;
  };
  const pics = useProfilePics(list.items.map(otherOf));

  const renderChat = ({ item }) => {
    const others = (item.users || []).filter((u) => u !== me?.userName);
    const oneToOne = others.length === 1;
    const youBlocked = oneToOne && blocked.has(others[0]);
    const title = chatTitle(item, me?.userName);
    const preview = youBlocked ? `You blocked @${others[0]}` : previewText(item.message);
    return (
      <Pressable
        onPress={() => router.push(`/chat/${encodeURIComponent(chatIdOf(item))}`)}
        accessibilityRole="button"
        accessibilityLabel={`${title}. ${preview}. ${listTime(item.time)}`}
        style={({ pressed }) => [styles.row, pressed && { backgroundColor: colors.surface }]}
      >
        <Avatar uri={oneToOne ? (pics[others[0]] || (realImage(item.chatPhoto) ? item.chatPhoto : null)) : item.chatPhoto} name={oneToOne ? others[0] : title} size={50} />
        <View style={{ flex: 1, minWidth: 0, gap: 2 }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
            <Text style={[type.bodyStrong, { flex: 1 }]} numberOfLines={1}>{title}</Text>
            <Text style={type.tiny}>{listTime(item.time)}</Text>
          </View>
          <Text style={[type.small, youBlocked && { fontStyle: 'italic' }]} numberOfLines={1}>{preview}</Text>
        </View>
      </Pressable>
    );
  };

  return (
    <SafeAreaView edges={['top']} style={styles.screen}>
      <View style={styles.header}>
        <Text style={[type.display, { flex: 1 }]} accessibilityRole="header">Messages</Text>
        <IconButton icon="edit" label="New message" onPress={() => router.push('/new-chat')} />
      </View>
      <TimeoutNotice style={{ marginHorizontal: space[4], marginBottom: 8 }} />
      <PushPrompt text="Know when someone messages you, even when the app is closed." style={{ marginHorizontal: space[4], marginBottom: 8 }} />
      <FlatList
        data={list.items}
        keyExtractor={(c) => chatIdOf(c)}
        renderItem={renderChat}
        onEndReached={list.loadMore}
        refreshControl={<RefreshControl refreshing={list.refreshing} onRefresh={list.refresh} tintColor={colors.accent} />}
        ListEmptyComponent={list.status === 'loading' ? <Loading style={{ paddingTop: 60 }} />
          : list.status === 'error' ? <EmptyState icon="wifi-off" title="Couldn't load your messages" text={list.error} action={<Button title="Try again" variant="secondary" onPress={list.retry} />} />
            : <EmptyState icon="message-circle" title="No messages yet" text="Start a conversation with an artist you'd like to work with." action={<Button title="New message" icon="edit" onPress={() => router.push('/new-chat')} />} />}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  header: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: space[4], paddingTop: 6, paddingBottom: 12 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: space[4], paddingVertical: 10, minHeight: 72 },
});
