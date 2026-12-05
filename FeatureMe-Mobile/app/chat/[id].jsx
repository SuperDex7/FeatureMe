import React, { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, KeyboardAvoidingView, Linking, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { Image } from 'expo-image';
import * as DocumentPicker from 'expo-document-picker';
import * as ImagePicker from 'expo-image-picker';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Screen } from '../../components/Chrome';
import { Avatar, Button, Icon, IconButton, Loading, Notice, ScreenHeader, realImage } from '../../components/ui/kit';
import { confirmBlock, doUnblock, showActions, showReport } from '../../components/Sheets';
import { colors, space, type, fonts } from '../../theme';
import { useAudio } from '../../contexts/AudioContext';
import { errorMessage } from '../../services/api';
import {
  announceLeave, chatTitle, findChat, followChat, getMessages, knownChat, parseMessage, removePerson, sendFile, sendMessage,
} from '../../services/chats';
import { isConnected, onConnectionChange } from '../../services/live';
import { timedOutUntil, useBlocked, useSession } from '../../services/session';
import { setOpenChat } from '../../services/push';
import { clock, dayLabel, fileSize } from '../../utils/format';
import useProfilePics from '../../utils/useProfilePics';

const PAGE = 20;
const keyOf = (m) => m.id || `${m.sender}-${m.time}-${m.message}`;

export default function Chat() {
  const { id } = useLocalSearchParams();
  const chatId = decodeURIComponent(String(id || ''));
  const insets = useSafeAreaInsets();
  const { user: me } = useSession();
  const blocked = useBlocked();
  const [chat, setChat] = useState(() => knownChat(chatId));
  const [messages, setMessages] = useState([]); // newest first
  const [status, setStatus] = useState('loading');
  const [olderPage, setOlderPage] = useState(1);
  const [noMore, setNoMore] = useState(false);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [connected, setConnected] = useState(isConnected());

  const merge = useCallback((incoming) => {
    setMessages((prev) => {
      const seen = new Set(prev.map(keyOf));
      const fresh = incoming.filter((m) => !seen.has(keyOf(m)));
      if (!fresh.length) return prev;
      return [...fresh, ...prev].sort((a, b) => new Date(b.time) - new Date(a.time));
    });
  }, []);

  const loadNewest = useCallback(() => getMessages(chatId, 0, PAGE).then((page) => {
    merge(page);
    if (page.length < PAGE) setNoMore(true);
  }), [chatId, merge]);

  // While this chat is on screen, its new messages don't also pop up as banners
  useFocusEffect(useCallback(() => {
    setOpenChat(chatId);
    return () => setOpenChat(null);
  }, [chatId]));

  useEffect(() => {
    let alive = true;
    findChat(chatId).then((c) => { if (alive && c) setChat(c); }).catch(() => {});
    loadNewest()
      .then(() => alive && setStatus('ready'))
      .catch(() => alive && setStatus('error'));
    const stop = followChat(chatId, {
      onMessage: (m) => merge([m]),
      onReconnect: () => loadNewest().catch(() => {}),
    });
    const off = onConnectionChange(setConnected);
    return () => {
      alive = false;
      stop();
      off();
    };
  }, [chatId, loadNewest, merge]);

  const loadOlder = async () => {
    if (loadingOlder || noMore || status !== 'ready') return;
    setLoadingOlder(true);
    try {
      const page = await getMessages(chatId, olderPage, PAGE);
      merge(page);
      setOlderPage((p) => p + 1);
      if (page.length < PAGE) setNoMore(true);
    } catch {
      // Scrolling up again retries
    } finally {
      setLoadingOlder(false);
    }
  };

  const others = (chat?.users || []).filter((u) => u !== me?.userName);
  const oneToOne = others.length === 1;
  const other = oneToOne ? others[0] : null;
  const youBlocked = oneToOne && blocked.has(other);
  const title = chat ? chatTitle(chat, me?.userName) : 'Conversation';
  const pics = useProfilePics(others);
  // 1:1 chats show the other person; groups show the chat photo, or the first letter of the name
  const headerPic = oneToOne ? (pics[other] || (realImage(chat?.chatPhoto) ? chat.chatPhoto : null)) : chat?.chatPhoto;
  const openOther = () => router.push(`/profile/${encodeURIComponent(other)}`);

  const menu = () => {
    const actions = [];
    if (oneToOne) {
      actions.push({ label: `View @${other}'s profile`, avatar: { uri: pics[other], name: other }, onPress: openOther });
      actions.push(youBlocked
        ? { label: `Unblock @${other}`, icon: 'slash', onPress: () => doUnblock(other) }
        : { label: `Block @${other}`, icon: 'slash', danger: true, onPress: () => confirmBlock(other) });
    } else {
      others.forEach((u) => actions.push({ label: `@${u}`, avatar: { uri: pics[u], name: u }, onPress: () => router.push(`/profile/${encodeURIComponent(u)}`) }));
    }
    actions.push({
      label: 'Leave conversation',
      icon: 'log-out',
      danger: true,
      onPress: () => Alert.alert('Leave this conversation?', "You won't get its messages any more.", [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Leave',
          style: 'destructive',
          onPress: async () => {
            try {
              announceLeave(chatId, me.userName);
              await removePerson(chatId, me.userName);
              router.back();
            } catch (err) {
              Alert.alert("Couldn't leave", errorMessage(err));
            }
          },
        },
      ]),
    });
    showActions({ title, actions });
  };

  return (
    <Screen player={false}>
      <ScreenHeader
        title={title}
        avatar={chat ? <Avatar uri={headerPic} name={oneToOne ? other : title} size={36} /> : null}
        onTitlePress={chat ? (oneToOne ? openOther : menu) : undefined}
        titleLabel={oneToOne ? `${title}. View profile` : `${title}. See people`}
        subtitle={youBlocked ? 'Blocked' : oneToOne ? undefined : `${(chat?.users || []).length || ''} people`.trim()}
        right={<IconButton icon="more-horizontal" label="Conversation options" plain onPress={menu} />}
      />
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined} keyboardVerticalOffset={insets.top + 52}>
        {status === 'loading' ? <Loading /> : status === 'error' ? (
          <View style={{ padding: space[4] }}><Notice tone="danger" icon="wifi-off">Couldn't load this conversation. Go back and try again.</Notice></View>
        ) : (
          <FlatList
            inverted
            data={messages}
            keyExtractor={keyOf}
            renderItem={({ item, index }) => (
              <MessageRow
                message={item}
                next={messages[index + 1]}
                me={me}
                blocked={blocked}
                group={!oneToOne}
              />
            )}
            contentContainerStyle={{ padding: space[4], gap: 4 }}
            onEndReached={loadOlder}
            onEndReachedThreshold={0.3}
            ListFooterComponent={loadingOlder ? <ActivityIndicator color={colors.accent} style={{ margin: 12 }} /> : null}
            ListEmptyComponent={<Text style={[type.small, styles.empty]}>No messages yet. Say hello.</Text>}
            keyboardDismissMode="interactive"
            keyboardShouldPersistTaps="handled"
          />
        )}
        {youBlocked ? (
          <View style={[styles.blockedBar, { paddingBottom: Math.max(insets.bottom, 12) }]}>
            <Text style={[type.body, { textAlign: 'center' }]}>You blocked @{other}. Unblock them to send messages.</Text>
            <Button title="Unblock" variant="secondary" onPress={() => doUnblock(other)} />
          </View>
        ) : (
          <Composer chatId={chatId} me={me} connected={connected} bottom={insets.bottom} onSent={merge} />
        )}
      </KeyboardAvoidingView>
    </Screen>
  );
}

function MessageRow({ message, next, me, blocked, group }) {
  const audio = useAudio();
  const parsed = parseMessage(message);
  const mine = message.sender === me?.userName;
  // "next" is the older message (the list is inverted): show a day label when the day changes
  const newDay = !next || new Date(next.time).toDateString() !== new Date(message.time).toDateString();
  const dayHeader = newDay && message.time ? <Text style={[type.tiny, styles.day]}>{dayLabel(message.time)}</Text> : null;

  if (parsed.kind === 'system') {
    return <View>{dayHeader}<Text style={[type.tiny, styles.system]}>{parsed.text}</Text></View>;
  }
  if (!mine && blocked.has(message.sender)) {
    return (
      <View>
        {dayHeader}
        <View style={[styles.bubble, styles.hidden]}>
          <Text style={[type.small, { fontStyle: 'italic' }]}>Message from @{message.sender} hidden (you blocked them)</Text>
        </View>
      </View>
    );
  }

  const options = () => {
    if (mine || !me) return;
    showActions({
      title: `Message from @${message.sender}`,
      actions: [
        { label: 'Report message', icon: 'flag', onPress: () => showReport({ type: 'MESSAGE', targetId: message.id, subject: `this message from @${message.sender}` }) },
        { label: `Block @${message.sender}`, icon: 'slash', danger: true, onPress: () => confirmBlock(message.sender) },
      ],
    });
  };

  let body;
  if (parsed.kind === 'file') {
    if (parsed.fileKind === 'image' && parsed.url) {
      body = <Image source={{ uri: parsed.url }} style={styles.image} contentFit="cover" accessibilityLabel={parsed.name} />;
    } else if (parsed.fileKind === 'audio' && parsed.url) {
      const track = { id: `chat-${parsed.url}`, title: parsed.name, music: parsed.url, author: { userName: message.sender }, noView: true };
      const playing = audio.isCurrent(track) && audio.playing;
      body = (
        <Pressable onPress={() => audio.play(track)} style={styles.file} accessibilityRole="button" accessibilityLabel={`${playing ? 'Pause' : 'Play'} ${parsed.name}`}>
          <Icon name={playing ? 'pause' : 'play'} size={18} color={mine ? colors.accentInk : colors.text} />
          <Text style={[styles.fileName, mine && { color: colors.accentInk }]} numberOfLines={1}>{parsed.name}</Text>
        </Pressable>
      );
    } else {
      body = (
        <Pressable onPress={() => parsed.url && Linking.openURL(parsed.url)} style={styles.file} accessibilityRole="link">
          <Icon name="file" size={18} color={mine ? colors.accentInk : colors.text} />
          <Text style={[styles.fileName, mine && { color: colors.accentInk }]} numberOfLines={1}>{parsed.name}{parsed.size ? ` · ${fileSize(parsed.size)}` : ''}</Text>
        </Pressable>
      );
    }
  } else {
    body = <Text style={[styles.text, mine && { color: colors.accentInk }]} selectable>{parsed.text}</Text>;
  }

  return (
    <View>
      {dayHeader}
      <Pressable
        onLongPress={options}
        delayLongPress={300}
        accessibilityHint={mine ? undefined : 'Long press to report or block'}
        style={[styles.bubble, mine ? styles.mine : styles.theirs, parsed.fileKind === 'image' && { padding: 4 }]}
      >
        {group && !mine ? <Text style={styles.sender}>{message.sender}</Text> : null}
        {body}
        <Text style={[styles.time, mine && { color: 'rgba(14,15,19,0.6)' }]}>{clock(message.time)}</Text>
      </Pressable>
    </View>
  );
}

function Composer({ chatId, me, connected, bottom, onSent }) {
  const [text, setText] = useState('');
  const [uploading, setUploading] = useState(null); // 0..1
  const [warning, setWarning] = useState(null);
  const timedOut = timedOutUntil(me);
  const inputRef = useRef(null);

  const send = () => {
    const value = text.trim();
    if (!value) return;
    if (!sendMessage(chatId, value, me.userName)) {
      setWarning('Reconnecting… Try again in a moment.');
      return;
    }
    setWarning(null);
    setText('');
  };

  const upload = async (file) => {
    setUploading(0);
    try {
      await sendFile(chatId, file, setUploading);
    } catch (err) {
      Alert.alert("Couldn't send the file", errorMessage(err));
    } finally {
      setUploading(null);
    }
  };

  const attach = () => showActions({
    title: 'Send',
    actions: [
      {
        label: 'Photo or video',
        icon: 'image',
        onPress: async () => {
          const result = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images', 'videos'], quality: 0.85 });
          if (!result.canceled && result.assets?.[0]) {
            const a = result.assets[0];
            upload({ uri: a.uri, name: a.fileName || `photo-${Date.now()}.jpg`, mimeType: a.mimeType || 'image/jpeg' });
          }
        },
      },
      {
        label: 'File or audio',
        icon: 'paperclip',
        onPress: async () => {
          const result = await DocumentPicker.getDocumentAsync({ copyToCacheDirectory: true });
          if (!result.canceled && result.assets?.[0]) upload(result.assets[0]);
        },
      },
    ],
  });

  if (timedOut) {
    return <View style={[styles.composer, { paddingBottom: Math.max(bottom, 10) }]}><Text style={type.small}>You can't send messages while you're timed out.</Text></View>;
  }

  return (
    <View style={{ backgroundColor: colors.bar }}>
      {!connected || warning ? <Text style={[type.tiny, styles.warning]}>{warning || 'Connecting…'}</Text> : null}
      {uploading !== null ? <Text style={[type.tiny, styles.warning]}>Sending file… {Math.round(uploading * 100)}%</Text> : null}
      <View style={[styles.composer, { paddingBottom: Math.max(bottom, 10) }]}>
        <IconButton icon="plus" label="Send a photo or file" onPress={attach} size={40} />
        <TextInput
          ref={inputRef}
          value={text}
          onChangeText={setText}
          placeholder="Message"
          placeholderTextColor={colors.muted}
          selectionColor={colors.accent}
          style={styles.input}
          multiline
          maxLength={2000}
          accessibilityLabel="Message"
        />
        <Pressable onPress={send} disabled={!text.trim()} accessibilityRole="button" accessibilityLabel="Send" style={[styles.send, !text.trim() && { opacity: 0.4 }]}>
          <Icon name="arrow-up" size={18} color={colors.accentInk} />
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  empty: { textAlign: 'center', paddingVertical: 40, transform: [{ scaleY: -1 }] },
  day: { textAlign: 'center', marginVertical: 10 },
  system: { textAlign: 'center', marginVertical: 6, paddingHorizontal: 20 },
  bubble: { maxWidth: '80%', paddingHorizontal: 12, paddingVertical: 8, borderRadius: 18, marginVertical: 1 },
  mine: { alignSelf: 'flex-end', backgroundColor: colors.accent, borderBottomRightRadius: 6 },
  theirs: { alignSelf: 'flex-start', backgroundColor: colors.surface2, borderBottomLeftRadius: 6 },
  hidden: { alignSelf: 'flex-start', borderWidth: 1, borderStyle: 'dashed', borderColor: colors.borderStrong },
  sender: { color: colors.accentText, fontSize: 12, fontWeight: '600', marginBottom: 2, fontFamily: fonts.w600 },
  text: { color: colors.text, fontSize: 15, lineHeight: 20, fontFamily: fonts.w400 },
  time: { fontSize: 10, color: colors.muted, alignSelf: 'flex-end', marginTop: 2, fontFamily: fonts.w400 },
  image: { width: 220, height: 220, borderRadius: 14 },
  file: { flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 36, maxWidth: 240 },
  fileName: { color: colors.text, fontSize: 14, fontWeight: '600', flexShrink: 1, fontFamily: fonts.w600 },
  blockedBar: { padding: space[4], gap: 12, alignItems: 'center', borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border, backgroundColor: colors.bar },
  composer: { flexDirection: 'row', alignItems: 'flex-end', gap: 8, paddingHorizontal: space[3], paddingTop: 8, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border, backgroundColor: colors.bar },
  input: { flex: 1, maxHeight: 120, minHeight: 40, paddingHorizontal: 14, paddingTop: 10, paddingBottom: 10, borderRadius: 20, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.borderStrong, color: colors.text, fontSize: 15, fontFamily: fonts.w400 },
  send: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center' },
  warning: { textAlign: 'center', paddingTop: 6, color: colors.premium },
});
