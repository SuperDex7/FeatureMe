// Shared frame for log in, sign up and forgot password
import React from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Redirect, router } from 'expo-router';
import { Image } from 'expo-image';
import { SafeAreaView } from 'react-native-safe-area-context';
import { IconButton } from './ui/kit';
import { colors, space, type } from '../theme';
import { openPrivacy, openTerms } from '../utils/links';
import { useSession } from '../services/session';

export default function AuthLayout({ title, subtitle, children, onBack, footer }) {
  const { status } = useSession();
  // Logged in (just now, or already): these screens aren't for you
  if (status === 'in') return <Redirect href="/feed" />;
  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }} edges={['top', 'bottom']}>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <View style={styles.top}>
          <IconButton icon="chevron-left" label="Back" plain iconSize={26} onPress={onBack || (() => (router.canGoBack() ? router.back() : router.replace('/')))} />
        </View>
        <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
          <Image source={require('../assets/images/PNGs/Logo-Gradient.png')} style={styles.logo} contentFit="contain" accessibilityIgnoresInvertColors />
          <Text style={[type.display, { textAlign: 'center' }]} accessibilityRole="header">{title}</Text>
          {subtitle ? <Text style={[type.body, { textAlign: 'center' }]}>{subtitle}</Text> : null}
          <View style={{ gap: 16, marginTop: space[4] }}>{children}</View>
          {footer}
          <Text style={[type.tiny, styles.legal]}>
            By continuing you agree to the{' '}
            <Text style={styles.link} onPress={openTerms} accessibilityRole="link">Terms of Service</Text> and{' '}
            <Text style={styles.link} onPress={openPrivacy} accessibilityRole="link">Privacy Policy</Text>.
          </Text>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

export function PasswordToggle({ shown, onToggle }) {
  return <IconButton icon={shown ? 'eye-off' : 'eye'} label={shown ? 'Hide password' : 'Show password'} plain size={36} iconSize={18} color={colors.muted} onPress={onToggle} />;
}

const styles = StyleSheet.create({
  top: { paddingHorizontal: 6 },
  content: { paddingHorizontal: space[6], paddingBottom: space[6], gap: 8, flexGrow: 1 },
  logo: { width: 56, height: 56, alignSelf: 'center', marginBottom: 8 },
  legal: { textAlign: 'center', marginTop: 'auto', paddingTop: space[8], lineHeight: 17 },
  link: { color: colors.accentText, textDecorationLine: 'underline' },
});
