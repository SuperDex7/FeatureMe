// Settings > Notifications: whether this phone gets pushes, and which kinds.
import React, { useEffect, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Switch, Text, View } from 'react-native';
import { Screen } from '../components/Chrome';
import { Button, Card, Icon, Loading, Notice, ScreenHeader } from '../components/ui/kit';
import { colors, space, type } from '../theme';
import { errorMessage } from '../services/api';
import { getPushSettings, turnOnPush, updatePushSettings, usePushPermission } from '../services/push';

const KINDS = [
  { key: 'messages', icon: 'message-circle', label: 'Messages', text: 'New messages, and being added to a chat' },
  { key: 'features', icon: 'users', label: 'Features', text: 'Requests to feature you, and answers to yours' },
  { key: 'sales', icon: 'dollar-sign', label: 'Sales', text: 'When someone buys your track, or you earn from a split' },
  { key: 'comments', icon: 'message-square', label: 'Comments', text: 'Comments on your posts' },
  { key: 'likes', icon: 'heart', label: 'Likes', text: 'Likes on your posts' },
  { key: 'follows', icon: 'user-plus', label: 'New followers', text: 'When someone follows you' },
  { key: 'downloads', icon: 'download', label: 'Downloads', text: 'When someone downloads your track' },
];

export default function NotificationSettings() {
  const permission = usePushPermission();
  const [settings, setSettings] = useState(null);
  const [error, setError] = useState(null);

  const fetchSettings = () => getPushSettings()
    .then((s) => { setSettings(s); setError(null); })
    .catch((err) => setError(errorMessage(err, "Couldn't load your settings.")));
  useEffect(() => { fetchSettings(); }, []);
  const load = () => {
    setError(null);
    fetchSettings();
  };

  const toggle = async (key, value) => {
    const before = settings;
    setSettings({ ...settings, [key]: value });
    try {
      setSettings(await updatePushSettings({ [key]: value }));
    } catch (err) {
      setSettings(before);
      setError(errorMessage(err, "Couldn't save that. Try again."));
    }
  };

  return (
    <Screen>
      <ScreenHeader title="Notifications" />
      <ScrollView contentContainerStyle={styles.content}>
        <PhoneStatus permission={permission} />

        {error ? (
          <Notice tone="danger" icon="alert-circle">{error}</Notice>
        ) : null}

        <View style={{ gap: 8 }}>
          <Text style={[type.label, { paddingHorizontal: 4 }]}>Notify me about</Text>
          <Card padded={false}>
            {!settings && !error ? <Loading style={{ paddingVertical: space[6] }} /> : null}
            {!settings && error ? (
              <View style={{ padding: space[4] }}><Button title="Try again" variant="secondary" onPress={load} /></View>
            ) : null}
            {settings ? KINDS.map((k, i) => (
              <Pressable
                key={k.key}
                onPress={() => toggle(k.key, !settings[k.key])}
                accessibilityRole="switch"
                accessibilityState={{ checked: Boolean(settings[k.key]) }}
                accessibilityLabel={`${k.label}. ${k.text}`}
                style={[styles.row, i < KINDS.length - 1 && styles.divider]}
              >
                <Icon name={k.icon} size={18} color={colors.text2} />
                <View style={{ flex: 1 }}>
                  <Text style={type.body}>{k.label}</Text>
                  <Text style={type.small}>{k.text}</Text>
                </View>
                <Switch
                  value={Boolean(settings[k.key])}
                  onValueChange={(v) => toggle(k.key, v)}
                  trackColor={{ true: colors.accent, false: colors.surface3 }}
                  thumbColor={colors.text}
                  activeThumbColor={colors.text}
                  ios_backgroundColor={colors.surface3}
                  accessibilityElementsHidden
                  importantForAccessibility="no"
                />
              </Pressable>
            )) : null}
          </Card>
          <Text style={[type.tiny, { paddingHorizontal: 4 }]}>
            These apply to every phone you're logged in on. You'll still see everything in Activity.
          </Text>
        </View>
      </ScrollView>
    </Screen>
  );
}

function PhoneStatus({ permission }) {
  const [busy, setBusy] = useState(false);
  if (permission === null) return null;
  if (permission === 'unsupported') {
    return <Notice icon="info">Notifications only work in the iPhone app.</Notice>;
  }
  if (permission === 'granted') {
    return <Notice icon="bell">Notifications are on for this phone.</Notice>;
  }
  const turnOn = async () => {
    setBusy(true);
    try {
      await turnOnPush();
    } finally {
      setBusy(false);
    }
  };
  return (
    <Card style={{ gap: 10 }}>
      <Text style={type.bodyStrong}>Notifications are off on this phone</Text>
      <Text style={type.small}>
        {permission === 'denied'
          ? 'Turn them on for FeatureMe in your iPhone Settings, under Notifications.'
          : 'Turn them on to hear about messages, feature requests and sales straight away.'}
      </Text>
      <Button title={permission === 'denied' ? 'Open iPhone Settings' : 'Turn on notifications'} onPress={turnOn} loading={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  content: { padding: space[4], gap: space[5], paddingBottom: space[10] },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: space[4], paddingVertical: 12, minHeight: 60 },
  divider: { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
});
