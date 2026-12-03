// FeatureMe design tokens: the same values as the website (react-feature/src/Styling/tokens.css).
import { Platform } from 'react-native';

export const colors = {
  bg: '#0e0f13',
  surface: '#161820',
  surface2: '#1d2029',
  surface3: '#2b2f3c',
  bar: '#13151b', // tab bar, player bar
  border: '#23262f',
  borderStrong: '#2a2e3a',
  text: '#eef0f5',
  text2: '#c9cdd8', // body copy on surfaces
  muted: '#a3a8b8', // secondary text; >= 4.5:1 on every surface
  accent: '#8f7ef5',
  accentInk: '#0e0f13', // text on accent
  accentSoft: 'rgba(143, 126, 245, 0.14)',
  accentText: '#b3a8fa', // links, "feat." lines
  accentLight: '#c7b9ff',
  premium: '#f2c49c',
  premiumSoft: 'rgba(242, 196, 156, 0.14)',
  danger: '#f28b8b',
  dangerSoft: 'rgba(242, 139, 139, 0.12)',
  overlay: 'rgba(5, 6, 9, 0.72)',
};

// The brand gradient, for artwork placeholders and banners
export const brandGradient = ['#974d9e', '#6a5fb4', '#5491cd'];

export const space = { 1: 4, 2: 8, 3: 12, 4: 16, 5: 20, 6: 24, 8: 32, 10: 40, 12: 48 };
export const radius = { sm: 8, md: 10, lg: 16, xl: 24, pill: 999 };
export const touch = 44; // minimum touch target

// System fonts: San Francisco on iPhone, Roboto on Android
const display = Platform.select({ ios: 'System', android: 'sans-serif-medium', default: 'System' });

export const type = {
  display: { fontSize: 28, fontWeight: '700', color: colors.text, letterSpacing: -0.4, fontFamily: display },
  title: { fontSize: 22, fontWeight: '700', color: colors.text, letterSpacing: -0.2, fontFamily: display },
  heading: { fontSize: 18, fontWeight: '600', color: colors.text },
  body: { fontSize: 15, color: colors.text2, lineHeight: 21 },
  bodyStrong: { fontSize: 15, fontWeight: '600', color: colors.text },
  small: { fontSize: 13, color: colors.muted, lineHeight: 18 },
  smallStrong: { fontSize: 13, fontWeight: '600', color: colors.text },
  tiny: { fontSize: 12, color: colors.muted },
  label: { fontSize: 12, fontWeight: '600', color: colors.muted, textTransform: 'uppercase', letterSpacing: 0.7 },
};

export const navTheme = {
  dark: true,
  colors: {
    primary: colors.accent,
    background: colors.bg,
    card: colors.bar,
    text: colors.text,
    border: colors.border,
    notification: colors.accent,
  },
  fonts: {
    regular: { fontFamily: 'System', fontWeight: '400' },
    medium: { fontFamily: 'System', fontWeight: '500' },
    bold: { fontFamily: 'System', fontWeight: '600' },
    heavy: { fontFamily: 'System', fontWeight: '700' },
  },
};
