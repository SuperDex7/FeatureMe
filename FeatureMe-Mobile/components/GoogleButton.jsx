// Google's sign-in button style: white, the "G" logo, "Continue with Google"
import React from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { Image } from 'expo-image';
import { radius } from '../theme';

export default function GoogleButton({ title = 'Continue with Google', onPress, busy, disabled }) {
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled}
      accessibilityRole="button"
      accessibilityLabel={title}
      style={({ pressed }) => [styles.button, pressed && { backgroundColor: '#f2f2f2' }]}
    >
      {busy ? <ActivityIndicator color="#1f1f1f" /> : (
        <View style={styles.inner}>
          <Image source={require('../assets/images/PNGs/google-g.png')} style={styles.logo} contentFit="contain" accessibilityIgnoresInvertColors />
          <Text style={styles.text}>{title}</Text>
        </View>
      )}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { height: 50, borderRadius: radius.md, backgroundColor: '#fff', alignItems: 'center', justifyContent: 'center', paddingHorizontal: 16 },
  inner: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  logo: { width: 20, height: 20 },
  // Sized to match Apple's button next to it
  text: { color: '#1f1f1f', fontSize: 19, fontWeight: '500' },
});
