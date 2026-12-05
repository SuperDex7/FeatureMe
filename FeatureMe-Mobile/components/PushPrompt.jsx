// Asks people to turn on notifications, at a moment it makes sense (Activity, Messages)
// rather than as soon as the app opens. Shown until they turn them on or tap "Not now".
import React, { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Button, Icon } from './ui/kit';
import { colors, radius, space, type } from '../theme';
import { dismissPushPrompt, pushPromptDismissed, turnOnPush, usePushPermission } from '../services/push';

export default function PushPrompt({ text, style }) {
  const permission = usePushPermission();
  const [dismissed, setDismissed] = useState(true);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    pushPromptDismissed().then((d) => alive && setDismissed(d));
    return () => { alive = false; };
  }, []);

  if (permission !== 'undetermined' || dismissed) return null;

  const turnOn = async () => {
    setBusy(true);
    try {
      await turnOnPush();
    } finally {
      setBusy(false);
      // Whatever they chose in Apple's dialog, don't ask again here
      setDismissed(true);
      dismissPushPrompt();
    }
  };
  const notNow = () => {
    setDismissed(true);
    dismissPushPrompt();
  };

  return (
    <View style={[styles.card, style]}>
      <View style={styles.icon}><Icon name="bell" size={20} color={colors.accentLight} /></View>
      <View style={{ flex: 1, gap: 4 }}>
        <Text style={type.bodyStrong}>Turn on notifications</Text>
        <Text style={type.small}>{text || 'Know when someone messages you, wants to feature you or buys your track.'}</Text>
        <View style={styles.actions}>
          <Button title="Turn on" size="sm" onPress={turnOn} loading={busy} />
          <Button title="Not now" size="sm" variant="ghost" onPress={notNow} disabled={busy} />
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    flexDirection: 'row',
    gap: 12,
    padding: space[4],
    borderRadius: radius.lg,
    backgroundColor: colors.accentSoft,
    borderWidth: 1,
    borderColor: 'rgba(143, 126, 245, 0.28)',
  },
  icon: {
    width: 36,
    height: 36,
    borderRadius: 18,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: 'rgba(143, 126, 245, 0.2)',
  },
  actions: { flexDirection: 'row', gap: 8, marginTop: 8 },
});
