// Apple's own "Sign in with Apple" / "Continue with Apple" button (Apple requires its look),
// with an "or" line under it. Shows nothing where Apple sign-in isn't available.
import React, { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import * as AppleAuthentication from 'expo-apple-authentication';
import { colors, radius, type } from '../theme';
import { signInWithApple, useAppleSignInAvailable } from '../services/appleSignIn';

export default function AppleSignInButton({ signUp = false, onError }) {
  const available = useAppleSignInAvailable();
  const [busy, setBusy] = useState(false);
  if (!available) return null;

  const press = async () => {
    if (busy) return;
    setBusy(true);
    onError?.(null);
    const result = await signInWithApple();
    setBusy(false);
    if (result.chooseUsername) {
      router.push({ pathname: '/apple-username', params: result.chooseUsername });
    } else if (result.ok === false) {
      onError?.(result.error);
    }
    // Logged in: the layout opens the app by itself
  };

  return (
    <View style={{ gap: 16 }}>
      <View>
        <AppleAuthentication.AppleAuthenticationButton
          buttonType={signUp ? AppleAuthentication.AppleAuthenticationButtonType.SIGN_UP : AppleAuthentication.AppleAuthenticationButtonType.CONTINUE}
          buttonStyle={AppleAuthentication.AppleAuthenticationButtonStyle.WHITE}
          cornerRadius={radius.md}
          style={styles.button}
          onPress={press}
        />
        {busy ? (
          <View style={styles.busy} pointerEvents="none">
            <ActivityIndicator color="#000" />
          </View>
        ) : null}
      </View>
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
  or: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  line: { flex: 1, height: StyleSheet.hairlineWidth, backgroundColor: colors.border },
});
