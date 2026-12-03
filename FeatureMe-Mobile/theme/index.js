// FeatureMe design tokens: the same values as the website (react-feature/src/Styling/tokens.css).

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

// Same fonts as the website: Inter for text, Space Grotesk for headings.
// Each weight is its own font file, so styles name the family for their weight.
export const fonts = {
  w400: 'Inter_400Regular',
  w500: 'Inter_500Medium',
  w600: 'Inter_600SemiBold',
  w700: 'Inter_700Bold',
  w800: 'Inter_800ExtraBold',
  display: 'SpaceGrotesk_700Bold',
  displayMedium: 'SpaceGrotesk_600SemiBold',
};

export const type = {
  display: { fontSize: 28, fontWeight: '700', color: colors.text, letterSpacing: -0.6, fontFamily: fonts.display },
  title: { fontSize: 22, fontWeight: '700', color: colors.text, letterSpacing: -0.3, fontFamily: fonts.display },
  heading: { fontSize: 18, fontWeight: '600', color: colors.text, fontFamily: fonts.displayMedium },
  body: { fontSize: 15, color: colors.text2, lineHeight: 21, fontFamily: fonts.w400 },
  bodyStrong: { fontSize: 15, fontWeight: '600', color: colors.text, fontFamily: fonts.w600 },
  small: { fontSize: 13, color: colors.muted, lineHeight: 18, fontFamily: fonts.w400 },
  smallStrong: { fontSize: 13, fontWeight: '600', color: colors.text, fontFamily: fonts.w600 },
  tiny: { fontSize: 12, color: colors.muted, fontFamily: fonts.w400 },
  label: { fontSize: 12, fontWeight: '600', color: colors.muted, textTransform: 'uppercase', letterSpacing: 0.7, fontFamily: fonts.w600 },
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
    regular: { fontFamily: fonts.w400, fontWeight: '400' },
    medium: { fontFamily: fonts.w500, fontWeight: '500' },
    bold: { fontFamily: fonts.w600, fontWeight: '600' },
    heavy: { fontFamily: fonts.w700, fontWeight: '700' },
  },
};
