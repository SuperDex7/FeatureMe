// "Continue with Apple" and "Continue with Google" (each in its own required style), with an
// "or" line under them. Shows only the ones this phone and build can use.
import React, { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { colors, radius, type } from '../theme';
import { AppleAuth, socialSignIn, useSocialSignIn } from '../services/socialSignIn';
import GoogleButton from './GoogleButton';

export default function SocialSignInButtons({ signUp = false, onError }) {
  const available = useSocialSignIn();
  const [busy, setBusy] = useState(null); // 'apple' | 'google' | null
  if (!available.apple && !available.google) return null;

  const press = (provider) => async () => {
    if (busy) return;
    setBusy(provider);
    onError?.(null);
    const result = await socialSignIn(provider);
    setBusy(null);
    if (result.chooseUsername) {
      router.push({ pathname: '/choose-username', params: result.chooseUsername });
    } else if (result.ok === false) {
      onError?.(result.error);
    }
    // Logged in: the layout opens the app by itself
  };

  return (
    <View style={{ gap: 12 }}>
      {available.apple ? (
        <View>
          <AppleAuth.AppleAuthenticationButton
            buttonType={signUp ? AppleAuth.AppleAuthenticationButtonType.SIGN_UP : AppleAuth.AppleAuthenticationButtonType.CONTINUE}
            buttonStyle={AppleAuth.AppleAuthenticationButtonStyle.WHITE}
            cornerRadius={radius.md}
            style={styles.button}
            onPress={press('apple')}
          />
          {busy === 'apple' ? <View style={styles.busy} pointerEvents="none"><ActivityIndicator color="#000" /></View> : null}
        </View>
      ) : null}
      {available.google ? (
        <GoogleButton title={signUp ? 'Sign up with Google' : 'Continue with Google'} onPress={press('google')} busy={busy === 'google'} disabled={Boolean(busy)} />
      ) : null}
      <View style={styles.or} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
        <View style={styles.line} />
        <Text style={type.small}>or</Text>
        <View style={styles.line} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  button: { width: '100%', height: 50 },
  busy: { ...StyleSheet.absoluteFillObject, alignItems: 'center', justifyContent: 'center', backgroundColor: 'rgba(255,255,255,0.85)', borderRadius: radius.md },
  or: { flexDirection: 'row', alignItems: 'center', gap: 12, marginTop: 4 },
  line: { flex: 1, height: StyleSheet.hairlineWidth, backgroundColor: colors.border },
});
