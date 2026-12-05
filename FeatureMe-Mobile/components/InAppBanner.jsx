// A push that arrives while the app is open drops down from the top here, instead
// of iPhone's own banner. Tap it to open what it's about; swipe it up or wait and
// it goes away. Several in a row replace each other (the newest is shown).
import React, { useEffect, useState } from 'react';
import { Animated, PanResponder, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Image } from 'expo-image';
import * as Haptics from 'expo-haptics';
import { FullWindowOverlay } from 'react-native-screens';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { colors, fonts, radius } from '../theme';
import { onInAppPush } from '../services/push';

const SHOW_FOR_MS = 4500;
const logo = require('../assets/images/PNGs/Logo-Gradient.png');

function Banner() {
  const insets = useSafeAreaInsets();
  const [banner, setBanner] = useState(null);
  // Made once (useState's starter), so they're the same object on every draw
  const [offset] = useState(() => new Animated.Value(-200));
  const [timer] = useState(() => ({ current: null })); // the auto-hide timer

  const hide = () => {
    clearTimeout(timer.current);
    Animated.timing(offset, { toValue: -200, duration: 200, useNativeDriver: true }).start(({ finished }) => {
      if (finished) setBanner(null);
    });
  };

  useEffect(() => onInAppPush((next) => {
    setBanner(next);
    offset.stopAnimation();
    Animated.spring(offset, { toValue: 0, useNativeDriver: true, bounciness: 4, speed: 14 }).start();
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light).catch(() => {});
    clearTimeout(timer.current);
    timer.current = setTimeout(hide, SHOW_FOR_MS);
  }), []); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => () => clearTimeout(timer.current), [timer]);

  // Swipe up to dismiss
  const [pan] = useState(() => PanResponder.create({
    onMoveShouldSetPanResponder: (_, g) => Math.abs(g.dy) > 6,
    onPanResponderGrant: () => clearTimeout(timer.current),
    onPanResponderMove: (_, g) => offset.setValue(Math.min(0, g.dy)),
    onPanResponderRelease: (_, g) => {
      if (g.dy < -25 || g.vy < -0.5) hide();
      else {
        Animated.spring(offset, { toValue: 0, useNativeDriver: true }).start();
        timer.current = setTimeout(hide, SHOW_FOR_MS);
      }
    },
  }));

  if (!banner) return null;

  const open = () => {
    hide();
    if (banner.url) router.push(banner.url);
  };

  return (
    <Animated.View
      pointerEvents="box-none"
      style={[styles.wrap, { top: insets.top + 6, transform: [{ translateY: offset }] }]}
      {...pan.panHandlers}
    >
      <Pressable
        onPress={open}
        accessibilityRole="button"
        accessibilityLabel={`${banner.title}. ${banner.body}${banner.url ? '. Opens it.' : ''}`}
        accessibilityLiveRegion="polite"
        style={({ pressed }) => [styles.card, pressed && { opacity: 0.85 }]}
      >
        <Image source={logo} style={styles.icon} contentFit="contain" accessibilityIgnoresInvertColors />
        <View style={{ flex: 1, minWidth: 0 }}>
          {banner.title ? <Text style={styles.title} numberOfLines={1}>{banner.title}</Text> : null}
          {banner.body ? <Text style={styles.body} numberOfLines={2}>{banner.body}</Text> : null}
        </View>
      </Pressable>
    </Animated.View>
  );
}

/** Drawn above everything, including screens that slide up (on iPhone) */
export default function InAppBanner() {
  if (Platform.OS === 'ios') {
    return (
      <FullWindowOverlay>
        <Banner />
      </FullWindowOverlay>
    );
  }
  return <Banner />;
}

const styles = StyleSheet.create({
  wrap: { position: 'absolute', left: 10, right: 10, zIndex: 1000 },
  card: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: 12,
    paddingHorizontal: 14,
    borderRadius: radius.lg,
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    shadowColor: '#000',
    shadowOpacity: 0.45,
    shadowRadius: 16,
    shadowOffset: { width: 0, height: 8 },
    elevation: 12,
  },
  icon: { width: 32, height: 32, borderRadius: 8 },
  title: { color: colors.text, fontSize: 15, fontFamily: fonts.w600 },
  body: { color: colors.muted, fontSize: 14, marginTop: 2, fontFamily: fonts.w400 },
});
