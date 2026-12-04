// Welcome screen for people who aren't logged in. Logged-in people go straight to the feed.
import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Redirect, router } from 'expo-router';
import { Image } from 'expo-image';
import { SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context';
import { Artwork, Button, Icon } from '../components/ui/kit';
import { colors, space, type, fonts } from '../theme';
import { openPrivacy, openTerms } from '../utils/links';
import { useSession } from '../services/session';
import { useLaunch } from '../services/launch';
import LaunchCountdown from '../components/LaunchCountdown';

const POINTS = [
  { icon: 'upload-cloud', text: 'Post your songs, beats and loops' },
  { icon: 'users', text: 'Invite artists to feature on your tracks' },
  { icon: 'message-circle', text: 'Message collaborators and get discovered' },
];

export default function Welcome() {
  const insets = useSafeAreaInsets();
  const { status } = useSession();
  const launch = useLaunch();
  if (status === 'in') return <Redirect href="/feed" />;
  // Before launch: the countdown instead of "Create an account"
  if (launch.status === 'closed') return <LaunchCountdown launchAt={launch.launchAt} offset={launch.offset} />;
  return (
    <SafeAreaView style={styles.screen} edges={['bottom']}>
      <Artwork seed="featureme" height={240 + insets.top} rounded={0}>
        <View style={[styles.heroInner, { paddingTop: insets.top }]}>
          <Image source={require('../assets/images/PNGs/Logo-Text-White.png')} style={styles.logo} contentFit="contain" accessibilityLabel="FeatureMe" />
        </View>
      </Artwork>
      <View style={styles.body}>
        <Text style={[type.display, { fontSize: 32, fontFamily: fonts.w400 }]} accessibilityRole="header">Make music together.</Text>
        <Text style={[type.body, { fontSize: 16, fontFamily: fonts.w400 }]}>FeatureMe is where musicians share tracks and feature on each other's.</Text>
        <View style={{ gap: 12, marginTop: 4 }}>
          {POINTS.map((p) => (
            <View key={p.icon} style={styles.point}>
              <View style={styles.pointIcon}><Icon name={p.icon} size={18} color={colors.accentText} /></View>
              <Text style={[type.body, { color: colors.text, flex: 1 }]}>{p.text}</Text>
            </View>
          ))}
        </View>
      </View>
      <View style={styles.actions}>
        <Button title="Create an account" size="lg" onPress={() => router.push('/signup')} />
        <Button title="Log in" size="lg" variant="secondary" onPress={() => router.push('/login')} />
        <Text style={[type.tiny, styles.legal]}>
          By continuing you agree to the{' '}
          <Text style={styles.link} onPress={openTerms} accessibilityRole="link">Terms of Service</Text> and{' '}
          <Text style={styles.link} onPress={openPrivacy} accessibilityRole="link">Privacy Policy</Text>.
        </Text>
      </View>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  heroInner: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  logo: { width: 210, height: 132 },
  body: { flex: 1, paddingHorizontal: space[6], paddingTop: space[6], gap: 10 },
  point: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  pointIcon: { width: 36, height: 36, borderRadius: 18, backgroundColor: colors.accentSoft, alignItems: 'center', justifyContent: 'center' },
  actions: { paddingHorizontal: space[6], paddingBottom: space[4], gap: 10 },
  legal: { textAlign: 'center', marginTop: 6, lineHeight: 17 },
  link: { color: colors.accentText, textDecorationLine: 'underline' },
});
