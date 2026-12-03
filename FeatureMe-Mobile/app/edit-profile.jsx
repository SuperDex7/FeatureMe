// Edit your picture, banner, bio, about, location and (Plus) social links
import React, { useState } from 'react';
import { Alert, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Image } from 'expo-image';
import * as ImagePicker from 'expo-image-picker';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Artwork, Avatar, Button, Field, Icon, IconButton, Notice, realImage } from '../components/ui/kit';
import { colors, radius, space, type, fonts } from '../theme';
import { errorMessage } from '../services/api';
import { updateProfile } from '../services/content';
import { refreshMe, useSession } from '../services/session';

const LIMITS = { bio: 50, about: 250, location: 50 };
const MAX_LINKS = 6;

export default function EditProfile() {
  const { user: me } = useSession();
  const plus = me?.role === 'USERPLUS';
  const [bio, setBio] = useState(me?.bio || '');
  const [about, setAbout] = useState(me?.about || '');
  const [location, setLocation] = useState(me?.location || '');
  const [links, setLinks] = useState(() => (me?.socialMedia || []).filter(Boolean));
  const [photo, setPhoto] = useState(null);
  const [banner, setBanner] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const pick = async (aspect, set) => {
    const result = await ImagePicker.launchImageLibraryAsync({
      mediaTypes: ['images'],
      // Editing would turn a GIF into a still image; Plus members can upload GIFs
      allowsEditing: !plus,
      aspect,
      quality: 0.85,
    });
    if (!result.canceled && result.assets?.[0]) set(result.assets[0]);
  };

  const fileOf = (a, prefix) => ({
    uri: a.uri,
    name: a.fileName || `${prefix}-${Date.now()}.${(a.mimeType || 'image/jpeg').split('/')[1] || 'jpg'}`,
    type: a.mimeType || 'image/jpeg',
  });

  const save = async () => {
    const cleanLinks = links.map((l) => l.trim()).filter(Boolean);
    const bad = cleanLinks.find((l) => !/^https?:\/\/\S+\.\S+/i.test(l));
    if (bad) {
      setError(`"${bad}" isn't a full link. Start it with https://`);
      return;
    }
    const form = new FormData();
    const data = { bio: bio.trim(), about: about.trim(), location: location.trim() };
    if (plus) data.socialMedia = cleanLinks;
    form.append('user', JSON.stringify(data));
    if (photo) form.append('pp', fileOf(photo, 'profile'));
    if (banner) form.append('banner', fileOf(banner, 'banner'));
    form.append('profilePicMethod', 'file');
    form.append('bannerMethod', 'file');
    setBusy(true);
    setError(null);
    try {
      await updateProfile(form);
      await refreshMe();
      router.back();
    } catch (err) {
      setError(errorMessage(err, "Couldn't save your profile. Try again."));
      setBusy(false);
    }
  };

  const close = () => {
    const changed = photo || banner || bio !== (me?.bio || '') || about !== (me?.about || '') || location !== (me?.location || '');
    if (!changed) return router.back();
    return Alert.alert('Discard your changes?', undefined, [
      { text: 'Keep editing', style: 'cancel' },
      { text: 'Discard', style: 'destructive', onPress: () => router.back() },
    ]);
  };

  if (!me) return null;
  const bannerUri = banner?.uri || realImage(me.banner);

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }} edges={['top', 'bottom']}>
      <View style={styles.top}>
        <IconButton icon="x" label="Close" plain onPress={close} />
        <Text style={[type.heading, { flex: 1, textAlign: 'center' }]} accessibilityRole="header">Edit profile</Text>
        <Button title="Save" size="sm" onPress={save} loading={busy} />
      </View>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView contentContainerStyle={{ paddingBottom: space[10] }} keyboardShouldPersistTaps="handled">
          <Pressable onPress={() => pick([3, 1], setBanner)} accessibilityRole="button" accessibilityLabel="Change banner">
            {bannerUri ? <Image source={{ uri: bannerUri }} style={styles.banner} contentFit="cover" /> : <Artwork seed={me.userName} height={130} rounded={0} />}
            <View style={styles.bannerEdit}><Icon name="camera" size={14} color={colors.text} /><Text style={styles.editText}>Banner</Text></View>
          </Pressable>
          <Pressable onPress={() => pick([1, 1], setPhoto)} style={styles.avatarWrap} accessibilityRole="button" accessibilityLabel="Change profile picture">
            {photo ? <Image source={{ uri: photo.uri }} style={styles.avatarImg} contentFit="cover" /> : <Avatar uri={me.profilePic} name={me.userName} size={82} />}
            <View style={styles.camera}><Icon name="camera" size={14} color={colors.accentInk} /></View>
          </Pressable>
          {plus ? <Text style={[type.tiny, { textAlign: 'center', marginTop: 6 }]}>Plus: GIFs work for your picture and banner</Text> : null}

          <View style={styles.form}>
            <Field label="Bio" value={bio} onChangeText={setBio} maxLength={LIMITS.bio} hint={`${bio.length}/${LIMITS.bio}`} placeholder="Singer, producer, guitarist…" />
            <Field label="Location" value={location} onChangeText={setLocation} maxLength={LIMITS.location} placeholder="City, country" />
            <Field label="About" value={about} onChangeText={setAbout} maxLength={LIMITS.about} multiline hint={`${about.length}/${LIMITS.about}`} placeholder="Your story, influences, gear, what you're looking for…" />

            <View style={{ gap: 10 }}>
              <Text style={styles.label}>Links</Text>
              {plus ? (
                <>
                  {links.map((link, i) => (
                    <Field
                      key={i}
                      value={link}
                      onChangeText={(v) => setLinks((arr) => arr.map((x, j) => (j === i ? v : x)))}
                      placeholder="https://instagram.com/you"
                      autoCapitalize="none"
                      autoCorrect={false}
                      keyboardType="url"
                      maxLength={300}
                      right={<IconButton icon="x" label="Remove link" plain size={36} iconSize={16} color={colors.muted} onPress={() => setLinks((arr) => arr.filter((_, j) => j !== i))} />}
                    />
                  ))}
                  {links.length < MAX_LINKS ? <Button title="Add a link" icon="plus" variant="secondary" size="sm" onPress={() => setLinks((arr) => [...arr, ''])} style={{ alignSelf: 'flex-start' }} /> : null}
                </>
              ) : (
                <Pressable onPress={() => router.push('/subscription')} style={styles.upsell} accessibilityRole="button">
                  <Icon name="link" size={18} color={colors.premium} />
                  <Text style={[type.small, { flex: 1 }]}>Add links to Instagram, Spotify, YouTube and more with FeatureMe Plus.</Text>
                  <Icon name="chevron-right" size={18} color={colors.muted} />
                </Pressable>
              )}
            </View>
            {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
          </View>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  top: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 6, paddingRight: space[4], minHeight: 52, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  banner: { width: '100%', height: 130 },
  bannerEdit: { position: 'absolute', right: 12, bottom: 10, flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 10, paddingVertical: 6, borderRadius: 14, backgroundColor: 'rgba(0,0,0,0.55)' },
  editText: { color: colors.text, fontSize: 12, fontWeight: '600', fontFamily: fonts.w600 },
  avatarWrap: { alignSelf: 'center', marginTop: -44, width: 88, height: 88, borderRadius: 44, borderWidth: 3, borderColor: colors.bg },
  avatarImg: { width: 82, height: 82, borderRadius: 41 },
  camera: { position: 'absolute', right: -4, bottom: -4, width: 28, height: 28, borderRadius: 14, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center', borderWidth: 2, borderColor: colors.bg },
  form: { padding: space[4], gap: space[5] },
  label: { fontSize: 13, fontWeight: '600', color: colors.text2, fontFamily: fonts.w600 },
  upsell: { flexDirection: 'row', alignItems: 'center', gap: 10, padding: 14, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface },
});
