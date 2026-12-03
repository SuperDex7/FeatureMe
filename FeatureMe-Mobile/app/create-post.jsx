// Post a track. Same rules as the website; selling licences is set up on featureme.co.
import React, { useEffect, useState } from 'react';
import { Alert, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import * as DocumentPicker from 'expo-document-picker';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Avatar, Button, Card, Chip, Field, Icon, IconButton, Notice, Segmented } from '../components/ui/kit';
import { TimeoutNotice } from '../components/Chrome';
import { useBuyMode } from '../components/PostCard';
import { colors, radius, space, type, fonts } from '../theme';
import api, { errorMessage } from '../services/api';
import { searchPeople } from '../services/content';
import { refreshMe, useBlocked, useSession } from '../services/session';
import { GENRES } from '../utils/genres';
import { fileSize } from '../utils/format';

const TITLE_MAX = 50;
const DESCRIPTION_MAX = 300;
// What each plan can upload. The server checks this too.
const UPLOAD_RULES = {
  USERPLUS: { extensions: ['mp3', 'wav'], maxMB: 90, label: 'MP3 or WAV, up to 90 MB', mimes: ['audio/mpeg', 'audio/mp3', 'audio/wav', 'audio/x-wav', 'audio/wave', 'audio/vnd.wave'] },
  USER: { extensions: ['mp3'], maxMB: 15, label: 'MP3, up to 15 MB', mimes: ['audio/mpeg', 'audio/mp3'] },
};

export default function CreatePost() {
  const { user: me } = useSession();
  const blocked = useBlocked();
  const buyMode = useBuyMode();
  const rules = me?.role === 'USERPLUS' ? UPLOAD_RULES.USERPLUS : UPLOAD_RULES.USER;
  const [file, setFile] = useState(null);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [tags, setTags] = useState([]);
  const [features, setFeatures] = useState([]);
  const [freeDownload, setFreeDownload] = useState(false);
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState({ q: '', items: [] });
  const [errors, setErrors] = useState({});
  const [progress, setProgress] = useState(null);
  const [submitError, setSubmitError] = useState(null);

  const q = query.trim();
  useEffect(() => {
    if (!q) return undefined;
    const t = setTimeout(() => {
      searchPeople(q, 0, 8)
        .then((r) => setSearch({ q, items: r.items }))
        .catch(() => setSearch({ q, items: [] }));
    }, 300);
    return () => clearTimeout(t);
  }, [q]);
  const found = q && search.q === q
    ? search.items.filter((u) => u.userName !== me?.userName && !blocked.has(u.userName) && !features.some((f) => f.userName === u.userName))
    : [];

  const pick = async () => {
    const result = await DocumentPicker.getDocumentAsync({ type: rules.mimes, copyToCacheDirectory: true });
    if (result.canceled || !result.assets?.[0]) return;
    const a = result.assets[0];
    const ext = (a.name || '').split('.').pop().toLowerCase();
    if (!rules.extensions.includes(ext)) {
      setErrors((e) => ({ ...e, file: me?.role === 'USERPLUS' ? 'Upload an MP3 or WAV file.' : 'Free accounts can upload MP3 files. Get Plus to upload WAV.' }));
      return;
    }
    if (a.size && a.size > rules.maxMB * 1024 * 1024) {
      setErrors((e) => ({ ...e, file: `That file is ${fileSize(a.size)}. The limit on your plan is ${rules.maxMB} MB.` }));
      return;
    }
    setErrors((e) => ({ ...e, file: null }));
    setFile(a);
    if (!title) setTitle((a.name || '').replace(/\.[^.]+$/, '').slice(0, TITLE_MAX));
  };

  const toggleTag = (g) => setTags((t) => (t.includes(g) ? t.filter((x) => x !== g) : [...t, g]));

  const submit = async () => {
    const next = {};
    if (!file) next.file = 'Add an audio file to post.';
    if (!title.trim()) next.title = 'Give your track a title.';
    if (!tags.length) next.tags = 'Pick at least one tag so people can find it.';
    setErrors(next);
    if (Object.values(next).some(Boolean)) return;

    const form = new FormData();
    form.append('post', JSON.stringify({
      title: title.trim(),
      description: description.trim(),
      features: features.map((u) => u.userName),
      genre: tags,
      music: '',
      freeDownload,
    }));
    let mime = file.mimeType || 'audio/mpeg';
    if (/wave/i.test(mime)) mime = 'audio/wav'; // the server doesn't accept audio/vnd.wave
    form.append('file', { uri: file.uri, name: file.name || `track-${Date.now()}.mp3`, type: mime });

    setProgress(0);
    setSubmitError(null);
    try {
      const { data } = await api.post('/posts/create', form, {
        timeout: 0, // big files on slow connections
        onUploadProgress: (e) => { if (e.total) setProgress(e.loaded / e.total); },
      });
      refreshMe().catch(() => {});
      if (data?.id) router.replace(`/post/${data.id}`);
      else router.back();
    } catch (err) {
      setSubmitError(errorMessage(err, 'The upload failed. Try again.'));
      setProgress(null);
    }
  };

  const close = () => {
    if (progress !== null) return;
    if (file || title || description) {
      Alert.alert('Discard this post?', undefined, [
        { text: 'Keep editing', style: 'cancel' },
        { text: 'Discard', style: 'destructive', onPress: () => router.back() },
      ]);
    } else router.back();
  };

  const uploading = progress !== null;

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }} edges={['top', 'bottom']}>
      <View style={styles.top}>
        <IconButton icon="x" label="Close" plain onPress={close} />
        <Text style={[type.heading, { flex: 1, textAlign: 'center' }]} accessibilityRole="header">New post</Text>
        <View style={{ width: 44 }} />
      </View>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
          <TimeoutNotice />

          <View style={{ gap: 6 }}>
            <Text style={styles.label}>Track</Text>
            <Pressable onPress={pick} disabled={uploading} accessibilityRole="button" accessibilityLabel={file ? `Change file, ${file.name}` : 'Choose an audio file'} style={[styles.drop, errors.file && { borderColor: colors.danger }]}>
              <View style={styles.dropIcon}><Icon name={file ? 'music' : 'upload'} size={22} color={colors.accentText} /></View>
              <View style={{ flex: 1, minWidth: 0 }}>
                <Text style={type.bodyStrong} numberOfLines={1}>{file ? file.name : 'Choose an audio file'}</Text>
                <Text style={type.small}>{file ? `${fileSize(file.size)} · tap to change` : rules.label}</Text>
              </View>
            </Pressable>
            {errors.file ? <Text style={styles.error}>{errors.file}</Text> : null}
            {me?.role !== 'USERPLUS' ? (
              <Pressable onPress={() => router.push('/subscription')} accessibilityRole="link">
                <Text style={[type.tiny, { color: colors.premium }]}>Get Plus to upload WAV files up to 90 MB</Text>
              </Pressable>
            ) : null}
          </View>

          <Field label="Title" value={title} onChangeText={(v) => setTitle(v.slice(0, TITLE_MAX))} error={errors.title} hint={`${title.length}/${TITLE_MAX}`} editable={!uploading} />
          <Field label="Description (optional)" value={description} onChangeText={(v) => setDescription(v.slice(0, DESCRIPTION_MAX))} multiline hint={`${description.length}/${DESCRIPTION_MAX}`} editable={!uploading} />

          <View style={{ gap: 8 }}>
            <Text style={styles.label}>Tags</Text>
            <View style={styles.tags}>
              {GENRES.map((g) => <Chip key={g} label={g} selected={tags.includes(g)} onPress={() => toggleTag(g)} />)}
            </View>
            {errors.tags ? <Text style={styles.error}>{errors.tags}</Text> : null}
          </View>

          <View style={{ gap: 8 }}>
            <Text style={styles.label}>Feature artists (optional)</Text>
            <Text style={type.small}>They get a request and appear on the track once they approve.</Text>
            {features.length ? (
              <View style={styles.tags}>
                {features.map((u) => <Chip key={u.userName} label={`@${u.userName}  ✕`} selected onPress={() => setFeatures((f) => f.filter((x) => x.userName !== u.userName))} />)}
              </View>
            ) : null}
            <Field placeholder="Search artists" value={query} onChangeText={setQuery} autoCapitalize="none" autoCorrect={false} right={<Icon name="search" size={18} color={colors.muted} />} />
            {found.length ? (
              <Card padded={false}>
                {found.map((u, i) => (
                  <Pressable
                    key={u.userName}
                    onPress={() => { setFeatures((f) => [...f, u]); setQuery(''); }}
                    accessibilityRole="button"
                    accessibilityLabel={`Feature ${u.userName}`}
                    style={[styles.person, i > 0 && { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border }]}
                  >
                    <Avatar uri={u.profilePic} name={u.userName} size={32} />
                    <Text style={[type.bodyStrong, { flex: 1 }]}>{u.userName}</Text>
                    <Icon name="plus" size={18} color={colors.accentText} />
                  </Pressable>
                ))}
              </Card>
            ) : null}
          </View>

          <View style={{ gap: 8 }}>
            <Text style={styles.label}>Downloads</Text>
            <Segmented
              value={freeDownload ? 'free' : 'none'}
              onChange={(v) => setFreeDownload(v === 'free')}
              options={[{ value: 'none', label: 'Stream only' }, { value: 'free', label: 'Free download' }]}
            />
            {buyMode === 'link' ? <Text style={type.small}>To sell licences for this track, post it from featureme.co.</Text> : null}
          </View>

          {submitError ? <Notice tone="danger" icon="alert-circle">{submitError}</Notice> : null}
          {uploading ? (
            <View style={{ gap: 6 }}>
              <View style={styles.bar}><View style={[styles.barFill, { width: `${Math.round(progress * 100)}%` }]} /></View>
              <Text style={[type.small, { textAlign: 'center' }]}>{progress < 1 ? `Uploading… ${Math.round(progress * 100)}%` : 'Processing…'}</Text>
            </View>
          ) : null}
          <Button title="Post" size="lg" onPress={submit} loading={uploading} />
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  top: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 6, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  content: { padding: space[4], gap: space[5], paddingBottom: space[10] },
  label: { fontSize: 13, fontWeight: '600', color: colors.text2, fontFamily: fonts.w600 },
  error: { fontSize: 13, color: colors.danger, fontFamily: fonts.w400 },
  drop: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 14, borderRadius: radius.lg, borderWidth: 1, borderStyle: 'dashed', borderColor: colors.borderStrong, backgroundColor: colors.surface },
  dropIcon: { width: 44, height: 44, borderRadius: 22, backgroundColor: colors.accentSoft, alignItems: 'center', justifyContent: 'center' },
  tags: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  person: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 48, paddingHorizontal: 12 },
  bar: { height: 6, borderRadius: 3, backgroundColor: colors.surface3, overflow: 'hidden' },
  barFill: { height: 6, backgroundColor: colors.accent },
});
