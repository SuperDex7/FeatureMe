// The welcome screen before launch: a countdown, and a way in for early-access accounts
import React, { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Image } from 'expo-image';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Button } from './ui/kit';
import { colors, fonts, radius, space, type } from '../theme';
import { checkLaunch } from '../services/launch';

const pad = (n) => String(n).padStart(2, '0');

export default function LaunchCountdown({ launchAt, offset = 0, reservedName }) {
  const [now, setNow] = useState(() => Date.now() + offset);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now() + offset), 1000);
    return () => clearInterval(timer);
  }, [offset]);

  const left = Math.max(0, launchAt - now);
  // At zero, ask again: the server has opened by then and the normal welcome screen appears
  useEffect(() => {
    if (left > 0) return undefined;
    const timer = setTimeout(checkLaunch, 1500);
    return () => clearTimeout(timer);
  }, [left]);

  const s = Math.floor(left / 1000);
  const parts = [
    { value: String(Math.floor(s / 86400)), label: 'days' },
    { value: pad(Math.floor((s % 86400) / 3600)), label: 'hours' },
    { value: pad(Math.floor((s % 3600) / 60)), label: 'min' },
    { value: pad(s % 60), label: 'sec' },
  ];
  const when = new Date(launchAt).toLocaleString(undefined, {
    weekday: 'long', month: 'long', day: 'numeric', hour: 'numeric', minute: '2-digit',
  });

  return (
    <SafeAreaView style={styles.screen}>
      <View style={styles.center}>
        <Image source={require('../assets/images/PNGs/Logo-Text-White.png')} style={styles.logo} contentFit="contain" accessibilityLabel="FeatureMe" />
        {reservedName ? (
          <>
            <View style={styles.badge}><Text style={styles.badgeText}>You're on the list</Text></View>
            <Text style={[type.display, { fontSize: 30, textAlign: 'center' }]} accessibilityRole="header" numberOfLines={2}>
              @{reservedName} is yours
            </Text>
            <Text style={[type.body, { textAlign: 'center' }]}>We'll email you the moment FeatureMe opens. Log in then to get started.</Text>
          </>
        ) : (
          <>
            <Text style={[type.body, { textAlign: 'center' }]}>Make music with people who get it</Text>
            <Text style={[type.display, { fontSize: 34, textAlign: 'center' }]} accessibilityRole="header">
              {left > 0 ? 'Opening soon' : 'Opening now…'}
            </Text>
          </>
        )}
        <View style={styles.clock} accessible accessibilityRole="timer" accessibilityLabel={`FeatureMe opens ${when}`}>
          {parts.map((p) => (
            <View key={p.label} style={styles.unit}>
              <Text style={styles.num}>{p.value}</Text>
              <Text style={styles.label}>{p.label}</Text>
            </View>
          ))}
        </View>
        <Text style={[type.body, { textAlign: 'center' }]}>Opens {when}</Text>
      </View>
      <View style={styles.actions}>
        {reservedName ? null : <Button title="Reserve your username" size="lg" onPress={() => router.push('/signup')} />}
        <Button
          title={reservedName ? 'Have early access? Log in' : 'Log in'}
          variant="secondary"
          size="lg"
          onPress={() => (reservedName ? router.replace('/login') : router.push('/login'))}
        />
      </View>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 14, paddingHorizontal: space[6] },
  logo: { width: 200, height: 110 },
  clock: { flexDirection: 'row', gap: 8, marginVertical: 6 },
  unit: {
    width: 72,
    paddingVertical: 12,
    alignItems: 'center',
    gap: 4,
    borderRadius: radius.lg,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    backgroundColor: colors.surface2,
  },
  num: { color: colors.text, fontSize: 30, fontFamily: fonts.display, fontVariant: ['tabular-nums'] },
  label: { color: colors.muted, fontSize: 12, fontFamily: fonts.w500, textTransform: 'uppercase', letterSpacing: 0.6 },
  actions: { paddingHorizontal: space[6], paddingBottom: space[4], gap: 10 },
  badge: { paddingHorizontal: 12, paddingVertical: 4, borderRadius: 999, backgroundColor: colors.accentSoft },
  badgeText: { color: colors.accentText, fontSize: 13, fontFamily: fonts.w600 },
});
