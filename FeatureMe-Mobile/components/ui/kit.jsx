// The app's building blocks. Every screen is made from these, so the look stays consistent.
import React from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Feather, Ionicons } from '@expo/vector-icons';
import { Image } from 'expo-image';
import { LinearGradient } from 'expo-linear-gradient';
import { router } from 'expo-router';
import { brandGradient, colors, radius, space, touch, type, fonts } from '../../theme';

/** Feather icons; set="ion" for the few that need a filled version (e.g. a liked heart) */
export function Icon({ name, size = 20, color = colors.text, style, set }) {
  const Set = set === 'ion' ? Ionicons : Feather;
  return <Set name={name} size={size} color={color} style={style} />;
}

export function Txt({ variant = 'body', style, children, ...rest }) {
  return <Text style={[type[variant], style]} {...rest}>{children}</Text>;
}

const pressedStyle = ({ pressed }) => (pressed ? { opacity: 0.7 } : null);

/** variant: primary | secondary | ghost | danger */
export function Button({ title, onPress, variant = 'primary', icon, loading, disabled, style, size = 'md', accessibilityLabel }) {
  const v = buttonVariants[variant];
  const off = disabled || loading;
  return (
    <Pressable
      onPress={onPress}
      disabled={off}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel || title}
      accessibilityState={{ disabled: !!off, busy: !!loading }}
      style={(state) => [styles.button, size === 'lg' && styles.buttonLg, size === 'sm' && styles.buttonSm, v.box, off && styles.off, pressedStyle(state), style]}
    >
      {loading ? <ActivityIndicator color={v.text} /> : (
        <>
          {icon ? <Icon name={icon} size={18} color={v.text} /> : null}
          {title ? <Text style={[styles.buttonText, size === 'sm' && { fontSize: 13, fontFamily: fonts.w400 }, { color: v.text }]} numberOfLines={1}>{title}</Text> : null}
        </>
      )}
    </Pressable>
  );
}

const buttonVariants = {
  primary: { box: { backgroundColor: colors.accent }, text: colors.accentInk },
  secondary: { box: { backgroundColor: colors.surface2, borderWidth: 1, borderColor: colors.borderStrong }, text: colors.text },
  ghost: { box: { backgroundColor: 'transparent' }, text: colors.accentText },
  danger: { box: { backgroundColor: colors.dangerSoft, borderWidth: 1, borderColor: 'rgba(242,139,139,0.35)' }, text: colors.danger },
};

export function IconButton({ icon, onPress, label, badge, plain, size = touch, color = colors.text, style, iconSize = 20 }) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={badge ? `${label}, ${badge} new` : label}
      hitSlop={6}
      style={(state) => [
        styles.iconButton,
        { width: size, height: size },
        plain && styles.iconButtonPlain,
        pressedStyle(state),
        style,
      ]}
    >
      <Icon name={icon} size={iconSize} color={color} />
      {badge ? <Badge count={badge} style={styles.iconBadge} /> : null}
    </Pressable>
  );
}

export function Badge({ count, style, tone = 'accent' }) {
  if (!count) return null;
  return (
    <View style={[styles.badge, tone === 'neutral' && { backgroundColor: colors.surface3 }, style]}>
      <Text style={[styles.badgeText, tone === 'neutral' && { color: colors.text }]}>{count > 99 ? '99+' : count}</Text>
    </View>
  );
}

/** Only real uploaded images: the website stores defaults as "/dpp.jpg" and "/pb.jpg" */
export const realImage = (uri) => (typeof uri === 'string' && /^https?:\/\//i.test(uri) ? uri : null);

export function Avatar({ uri, name, size = 40, style }) {
  const letter = (name || '?').trim().charAt(0).toUpperCase();
  const box = { width: size, height: size, borderRadius: size / 2 };
  if (realImage(uri)) {
    return <Image source={{ uri }} style={[box, { backgroundColor: colors.surface3 }, style]} contentFit="cover" accessibilityIgnoresInvertColors />;
  }
  return (
    <View style={[box, styles.avatarFallback, style]}>
      <Text style={{ color: colors.accentLight, fontWeight: '700', fontSize: size * 0.4, fontFamily: fonts.w700 }}>{letter}</Text>
    </View>
  );
}

/** Square-ish artwork. Posts have no cover image, so this is the brand gradient with the title's initial. */
/**
 * Track artwork. Posts have no cover art of their own: like the website, they show the
 * artist's banner (image), over a gradient picked from seed for artists without one.
 */
export function Artwork({ seed = '', image, size, height, style, children, rounded = radius.md }) {
  const palettes = [
    brandGradient,
    ['#6a5fb4', '#5491cd', '#3f7fa8'],
    ['#974d9e', '#b0577c', '#6a5fb4'],
    ['#4b4f9e', '#6a5fb4', '#8f7ef5'],
    ['#2f6f8f', '#5491cd', '#6a5fb4'],
  ];
  let h = 0;
  for (let i = 0; i < seed.length; i += 1) h = (h * 31 + seed.charCodeAt(i)) >>> 0;
  const palette = palettes[h % palettes.length];
  const dims = size ? { width: size, height: size } : { height: height || 180 };
  return (
    <LinearGradient colors={palette} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={[dims, { borderRadius: rounded, overflow: 'hidden' }, style]}>
      {realImage(image) ? (
        <>
          <Image source={{ uri: image }} style={StyleSheet.absoluteFill} contentFit="cover" transition={150} accessibilityIgnoresInvertColors />
          {/* Keeps a title written over a photo readable */}
          {children ? <LinearGradient colors={['transparent', 'rgba(0,0,0,0.55)']} start={{ x: 0, y: 0.35 }} end={{ x: 0, y: 1 }} style={StyleSheet.absoluteFill} pointerEvents="none" /> : null}
        </>
      ) : null}
      {children}
    </LinearGradient>
  );
}

export function Chip({ label, selected, onPress, tone }) {
  const content = (
    <Text style={[styles.chipText, selected && styles.chipTextOn, tone === 'accent' && { color: colors.accentText }]} numberOfLines={1}>{label}</Text>
  );
  const box = [styles.chip, selected && styles.chipOn, tone === 'accent' && { backgroundColor: colors.accentSoft, borderColor: 'transparent' }];
  if (!onPress) return <View style={box}>{content}</View>;
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityState={{ selected: !!selected }} style={(s) => [box, styles.chipTap, pressedStyle(s)]}>
      {content}
    </Pressable>
  );
}

export const Field = React.forwardRef(function Field({ label, error, hint, style, inputStyle, multiline, right, ...rest }, ref) {
  return (
    <View style={[{ gap: 6 }, style]}>
      {label ? <Text style={styles.fieldLabel}>{label}</Text> : null}
      <View style={[styles.input, multiline && styles.inputMulti, error && { borderColor: colors.danger }]}>
        <TextInput
          ref={ref}
          placeholderTextColor={colors.muted}
          selectionColor={colors.accent}
          style={[styles.inputText, multiline && { textAlignVertical: 'top', minHeight: 90 }, inputStyle]}
          multiline={multiline}
          accessibilityLabel={label || rest.placeholder}
          {...rest}
        />
        {right}
      </View>
      {error ? <Text style={styles.fieldError} accessibilityLiveRegion="polite">{error}</Text> : hint ? <Text style={type.tiny}>{hint}</Text> : null}
    </View>
  );
});

export function Card({ style, children, padded = true }) {
  return <View style={[styles.card, padded && { padding: space[4] }, style]}>{children}</View>;
}

export function Divider({ style }) {
  return <View style={[{ height: StyleSheet.hairlineWidth, backgroundColor: colors.border }, style]} />;
}

export function Loading({ label, style }) {
  return (
    <View style={[styles.center, style]} accessibilityLabel={label || 'Loading'}>
      <ActivityIndicator color={colors.accent} size="large" />
      {label ? <Text style={[type.small, { marginTop: 12 }]}>{label}</Text> : null}
    </View>
  );
}

export function EmptyState({ icon = 'music', title, text, action, style }) {
  return (
    <View style={[styles.empty, style]}>
      <View style={styles.emptyIcon}><Icon name={icon} size={24} color={colors.accentText} /></View>
      <Text style={[type.heading, { textAlign: 'center' }]}>{title}</Text>
      {text ? <Text style={[type.small, { textAlign: 'center', maxWidth: 300 }]}>{text}</Text> : null}
      {action ? <View style={{ marginTop: 8 }}>{action}</View> : null}
    </View>
  );
}

/** A coloured notice: tone info | warning | danger */
export function Notice({ tone = 'info', icon, children, style }) {
  const tones = {
    info: { bg: colors.accentSoft, fg: colors.accentLight },
    warning: { bg: colors.premiumSoft, fg: colors.premium },
    danger: { bg: colors.dangerSoft, fg: colors.danger },
  };
  const t = tones[tone];
  return (
    <View style={[styles.notice, { backgroundColor: t.bg }, style]} accessibilityRole="alert">
      {icon ? <Icon name={icon} size={18} color={t.fg} style={{ marginTop: 1 }} /> : null}
      <Text style={[type.small, { color: t.fg, flex: 1 }]}>{children}</Text>
    </View>
  );
}

/** Two to four tabs in a pill track */
export function Segmented({ options, value, onChange, style }) {
  return (
    <View style={[styles.segmented, style]} accessibilityRole="tablist">
      {options.map((o) => {
        const on = o.value === value;
        return (
          <Pressable
            key={o.value}
            onPress={() => onChange(o.value)}
            accessibilityRole="tab"
            accessibilityState={{ selected: on }}
            accessibilityLabel={o.count ? `${o.label}, ${o.count}` : o.label}
            style={[styles.segment, on && styles.segmentOn]}
          >
            <Text style={[styles.segmentText, on && { color: colors.text, fontWeight: '600', fontFamily: fonts.w600 }]}>{o.label}</Text>
            {o.count ? <Badge count={o.count} tone={on ? 'accent' : 'neutral'} style={{ position: 'relative', top: 0, right: 0 }} /> : null}
          </Pressable>
        );
      })}
    </View>
  );
}

/** A top bar for pushed screens: back button, title, optional right-hand content */
export function ScreenHeader({ title, onBack, right, subtitle, border = true, avatar, onTitlePress, titleLabel }) {
  const titleBlock = (
    <>
      {avatar}
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text style={[type.heading, { fontSize: 17, fontFamily: fonts.w400 }]} numberOfLines={1} accessibilityRole="header">{title}</Text>
        {subtitle ? <Text style={type.tiny} numberOfLines={1}>{subtitle}</Text> : null}
      </View>
    </>
  );
  return (
    <View style={[styles.header, border && { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border }]}>
      <IconButton icon="chevron-left" label="Back" plain iconSize={26} onPress={onBack || (() => (router.canGoBack() ? router.back() : router.replace('/feed')))} />
      {onTitlePress ? (
        <Pressable onPress={onTitlePress} accessibilityRole="button" accessibilityLabel={titleLabel || title} style={({ pressed }) => [{ flex: 1, minWidth: 0, flexDirection: 'row', alignItems: 'center', gap: 10 }, pressed && { opacity: 0.7 }]}>
          {titleBlock}
        </Pressable>
      ) : (
        <View style={{ flex: 1, minWidth: 0, flexDirection: 'row', alignItems: 'center', gap: 10 }}>{titleBlock}</View>
      )}
      {right || <View style={{ width: touch }} />}
    </View>
  );
}

/** A tappable list row: icon, label, optional detail, chevron */
export function Row({ icon, label, detail, onPress, danger, last, right }) {
  return (
    <Pressable onPress={onPress} accessibilityRole="button" style={(s) => [styles.row, !last && styles.rowBorder, pressedStyle(s)]}>
      {icon ? <Icon name={icon} size={20} color={danger ? colors.danger : colors.text2} /> : null}
      <Text style={[type.bodyStrong, { flex: 1, fontWeight: '500', fontFamily: fonts.w500 }, danger && { color: colors.danger }]}>{label}</Text>
      {detail ? <Text style={type.small}>{detail}</Text> : null}
      {right !== undefined ? right : (onPress && !danger ? <Icon name="chevron-right" size={18} color={colors.muted} /> : null)}
    </Pressable>
  );
}

export const styles = StyleSheet.create({
  button: {
    minHeight: touch,
    paddingHorizontal: 18,
    borderRadius: radius.md,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
  },
  buttonLg: { minHeight: 52 },
  buttonSm: { minHeight: 36, paddingHorizontal: 12 },
  buttonText: { fontSize: 15, fontWeight: '700', fontFamily: fonts.w700 },
  off: { opacity: 0.5 },
  iconButton: {
    borderRadius: radius.pill,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
  },
  iconButtonPlain: { borderWidth: 0, backgroundColor: 'transparent' },
  iconBadge: { position: 'absolute', top: -3, right: -3 },
  badge: {
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    paddingHorizontal: 5,
    backgroundColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { color: colors.accentInk, fontSize: 11, fontWeight: '700', fontFamily: fonts.w700 },
  avatarFallback: { backgroundColor: colors.surface3, alignItems: 'center', justifyContent: 'center' },
  chip: {
    minHeight: 32,
    paddingHorizontal: 12,
    borderRadius: radius.pill,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
  },
  chipTap: { minHeight: 36, paddingHorizontal: 14 },
  chipOn: { backgroundColor: colors.text, borderColor: colors.text },
  chipText: { color: colors.text2, fontSize: 13, fontWeight: '500', fontFamily: fonts.w500 },
  chipTextOn: { color: colors.bg, fontWeight: '600', fontFamily: fonts.w600 },
  fieldLabel: { fontSize: 13, fontWeight: '600', color: colors.text2, fontFamily: fonts.w600 },
  input: {
    minHeight: 48,
    borderRadius: radius.md,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    backgroundColor: colors.surface,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 14,
  },
  inputMulti: { alignItems: 'flex-start', paddingVertical: 12 },
  inputText: { flex: 1, color: colors.text, fontSize: 16, minHeight: 46, paddingVertical: 0, fontFamily: fonts.w400 },
  fieldError: { fontSize: 13, color: colors.danger, fontFamily: fonts.w400 },
  card: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: space[6] },
  empty: { alignItems: 'center', gap: 8, paddingVertical: space[10], paddingHorizontal: space[6] },
  emptyIcon: { width: 52, height: 52, borderRadius: 26, backgroundColor: colors.accentSoft, alignItems: 'center', justifyContent: 'center', marginBottom: 4 },
  notice: { flexDirection: 'row', gap: 10, padding: 12, borderRadius: radius.md },
  segmented: { flexDirection: 'row', gap: 4, padding: 4, backgroundColor: colors.surface, borderRadius: 12 },
  segment: { flex: 1, minHeight: 40, borderRadius: 9, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 6 },
  segmentOn: { backgroundColor: colors.surface3 },
  segmentText: { color: colors.text2, fontSize: 14, fontWeight: '500', fontFamily: fonts.w500 },
  header: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 6, paddingBottom: 6, minHeight: 52 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 52, paddingHorizontal: space[4] },
  rowBorder: { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
});
