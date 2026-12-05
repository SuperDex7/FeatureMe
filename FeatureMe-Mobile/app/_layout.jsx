import React, { useEffect } from 'react';
import { Platform, View } from 'react-native';
import { router, Stack, ThemeProvider } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { useFonts } from 'expo-font';
import { Inter_400Regular, Inter_500Medium, Inter_600SemiBold, Inter_700Bold, Inter_800ExtraBold } from '@expo-google-fonts/inter';
import { SpaceGrotesk_600SemiBold, SpaceGrotesk_700Bold } from '@expo-google-fonts/space-grotesk';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import { AudioProvider } from '../contexts/AudioContext';
import { SheetHost } from '../components/Sheets';
import { colors, navTheme } from '../theme';
import { restoreSession, useSession } from '../services/session';
import { finishPendingPurchases } from '../services/buying';
import '../services/notifications'; // starts live updates when someone logs in
import { screenForPush, useLastPushTapped } from '../services/push';
import InAppBanner from '../components/InAppBanner';

SplashScreen.preventAutoHideAsync().catch(() => {});

const openedPushes = new Set();

export default function RootLayout() {
  const { status } = useSession();
  const [fontsLoaded, fontError] = useFonts({
    Inter_400Regular, Inter_500Medium, Inter_600SemiBold, Inter_700Bold, Inter_800ExtraBold,
    SpaceGrotesk_600SemiBold, SpaceGrotesk_700Bold,
  });
  // If a font fails to load, carry on with the system font rather than a stuck splash screen
  const ready = status !== 'loading' && (fontsLoaded || Boolean(fontError));

  useEffect(() => {
    restoreSession().catch(() => {});
  }, []);

  useEffect(() => {
    if (ready) SplashScreen.hideAsync().catch(() => {});
  }, [ready]);

  // A licence paid for in the App Store but not yet recorded (the app closed, no signal): record it now
  useEffect(() => {
    if (status === 'in' && Platform.OS === 'ios') finishPendingPurchases().catch(() => {});
  }, [status]);

  // A tapped push opens what it's about, once the app is ready and they're logged in
  const tapped = useLastPushTapped();
  useEffect(() => {
    const id = tapped?.notification?.request?.identifier;
    if (!ready || status !== 'in' || !id || openedPushes.has(id)) return undefined;
    openedPushes.add(id);
    const screen = screenForPush(tapped);
    if (!screen) return undefined;
    const timer = setTimeout(() => router.push(screen), 50); // after the navigator is mounted
    return () => clearTimeout(timer);
  }, [tapped, ready, status]);

  // While a saved login is checked the splash screen stays up. The navigator waits too,
  // so a link that opened the app (featureme.co/post/...) lands on the right screen.
  if (!ready) return <View style={{ flex: 1, backgroundColor: colors.bg }} />;
  const loggedIn = status === 'in';
  const modal = { presentation: 'modal' };

  return (
    <GestureHandlerRootView style={{ flex: 1, backgroundColor: colors.bg }}>
      <SafeAreaProvider>
        <ThemeProvider value={navTheme}>
          <AudioProvider>
            <StatusBar style="light" />
            <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.bg } }}>
              <Stack.Protected guard={loggedIn}>
                <Stack.Screen name="(tabs)" />
                <Stack.Screen name="post/[id]" />
                <Stack.Screen name="profile/[username]" />
                <Stack.Screen name="people/[username]" />
                <Stack.Screen name="chat/[id]" />
                <Stack.Screen name="new-chat" options={modal} />
                <Stack.Screen name="activity" />
                <Stack.Screen name="create-post" options={modal} />
                <Stack.Screen name="player" options={{ presentation: 'modal', gestureDirection: 'vertical' }} />
                <Stack.Screen name="edit-profile" options={modal} />
                <Stack.Screen name="settings" />
                <Stack.Screen name="blocked" />
                <Stack.Screen name="report-bug" options={modal} />
                <Stack.Screen name="notification-settings" />
                <Stack.Screen name="liked" />
                <Stack.Screen name="subscription" />
              </Stack.Protected>
              {/* Logged-out screens send you to the feed themselves once you're in */}
              <Stack.Screen name="index" />
              <Stack.Screen name="login" />
              <Stack.Screen name="signup" />
              <Stack.Screen name="reserved" options={{ gestureEnabled: false }} />
              <Stack.Screen name="choose-username" />
              <Stack.Screen name="forgot-password" />
              <Stack.Screen name="open-website" />
              <Stack.Screen name="+not-found" />
            </Stack>
            <SheetHost />
            {loggedIn ? <InAppBanner /> : null}
          </AudioProvider>
        </ThemeProvider>
      </SafeAreaProvider>
    </GestureHandlerRootView>
  );
}
