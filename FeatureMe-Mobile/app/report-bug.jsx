// "Report a bug" (Settings > About), with an optional screenshot from Photos.
// Goes to the admin page on the website, never to an inbox.
import React, { useState } from 'react';
import { Alert, KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Image } from 'expo-image';
import * as ImagePicker from 'expo-image-picker';
import Constants from 'expo-constants';
import * as Device from 'expo-device';
import { Button, Field, IconButton, Notice } from '../components/ui/kit';
import { colors, space, type } from '../theme';
import api, { errorMessage } from '../services/api';

const MIN = 10;
const MAX = 2000;
const MAX_BYTES = 5 * 1024 * 1024;

export default function ReportBug() {
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [shot, setShot] = useState(null); // an image picker asset
  const ready = text.trim().length >= MIN;

  const close = () => (router.canGoBack() ? router.back() : router.replace('/settings'));

  // Their screenshot is already in Photos; picking it there is the easy way
  const pickShot = async () => {
    const result = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], quality: 0.7 });
    const asset = result.canceled ? null : result.assets?.[0];
    if (!asset) return;
    if (asset.fileSize && asset.fileSize > MAX_BYTES) {
      setError('That picture is too big. Use one under 5 MB.');
      return;
    }
    setError(null);
    setShot(asset);
  };

  const send = async () => {
    if (!ready || busy) return;
    setBusy(true);
    setError(null);
    try {
      const fields = {
        description: text.trim(),
        page: 'Settings',
        platform: 'ios',
        device: [Device.modelName, Device.osName && `${Device.osName} ${Device.osVersion}`].filter(Boolean).join(', '),
        appVersion: Constants.expoConfig?.version,
      };
      if (shot) {
        const form = new FormData();
        Object.entries(fields).forEach(([key, value]) => value && form.append(key, String(value)));
        const isPng = shot.mimeType === 'image/png';
        form.append('screenshot', { uri: shot.uri, name: isPng ? 'screenshot.png' : 'screenshot.jpg', type: shot.mimeType || 'image/jpeg' });
        await api.post('/bug-reports', form, { timeout: 60000 });
      } else {
        await api.post('/bug-reports', fields);
      }
      Alert.alert('Thanks!', 'We got it and will take a look.');
      close();
    } catch (err) {
      setError(errorMessage(err, "Couldn't send that. Try again."));
    } finally {
      setBusy(false);
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }} edges={['top', 'bottom']}>
      <View style={styles.top}>
        <IconButton icon="x" label="Close" plain onPress={close} />
        <Text style={[type.heading, { flex: 1, textAlign: 'center' }]} accessibilityRole="header">Report a bug</Text>
        <Button title="Send" size="sm" onPress={send} loading={busy} disabled={!ready} />
      </View>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView contentContainerStyle={{ padding: space[4], gap: 12 }} keyboardShouldPersistTaps="handled">
          <Field
            label="What went wrong?"
            value={text}
            onChangeText={(t) => { setText(t); setError(null); }}
            maxLength={MAX}
            multiline
            autoFocus
            placeholder="What you did, what you expected, and what happened instead."
            hint="We'll also see your phone model and app version, to help us find it."
          />
          <View style={{ gap: 8 }}>
            <Text style={type.label}>Screenshot (optional)</Text>
            {shot ? (
              <View style={styles.shotRow}>
                <Image source={{ uri: shot.uri }} style={styles.shot} contentFit="contain" accessibilityLabel="Your screenshot" />
                <Button title="Remove" variant="secondary" size="sm" onPress={() => setShot(null)} disabled={busy} />
              </View>
            ) : (
              <Button title="Add a screenshot" icon="image" variant="secondary" onPress={pickShot} disabled={busy} style={{ alignSelf: 'flex-start' }} />
            )}
            <Text style={type.tiny}>Only we see it, and it's deleted once we've dealt with your report (90 days at most).</Text>
          </View>
          {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  shotRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 12 },
  shot: { width: 120, height: 220, borderRadius: 10, borderWidth: StyleSheet.hairlineWidth, borderColor: colors.border, backgroundColor: colors.surface },
  top: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 6, paddingRight: space[4], minHeight: 52, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
});
