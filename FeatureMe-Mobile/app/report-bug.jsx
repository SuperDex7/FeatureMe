// "Report a bug" (Settings > About). Goes to the admin page on the website, never to an inbox.
import React, { useState } from 'react';
import { Alert, KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import Constants from 'expo-constants';
import * as Device from 'expo-device';
import { Button, Field, IconButton, Notice } from '../components/ui/kit';
import { colors, space, type } from '../theme';
import api, { errorMessage } from '../services/api';

const MIN = 10;
const MAX = 2000;

export default function ReportBug() {
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const ready = text.trim().length >= MIN;

  const close = () => (router.canGoBack() ? router.back() : router.replace('/settings'));

  const send = async () => {
    if (!ready || busy) return;
    setBusy(true);
    setError(null);
    try {
      await api.post('/bug-reports', {
        description: text.trim(),
        page: 'Settings',
        platform: 'ios',
        device: [Device.modelName, Device.osName && `${Device.osName} ${Device.osVersion}`].filter(Boolean).join(', '),
        appVersion: Constants.expoConfig?.version,
      });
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
          {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  top: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 6, paddingRight: space[4], minHeight: 52, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
});
