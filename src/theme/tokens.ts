/** A soft tinted background with a readable foreground: chips, icon badges and status rows. */
export type Tint = { bg: string; fg: string };

const MOOD_GLOWS = ['#FF9B6E', '#B9A3F2', '#82B2FF', '#FFCB4D', '#7FEBA0'];

/**
 * The one place colours are defined. Nothing else in the app should contain a colour.
 * Text and background pairs are checked in tokens.test.ts (WCAG AA, 4.5:1).
 */
export const light = {
  isDark: false,
  background: '#F2F2F2', surface: '#FFFFFF', border: '#E2E2E2', inset: '#F2F2F2',
  primary: '#5B5FD6', onPrimary: '#FFFFFF', primaryTint: { bg: '#E9EAFD', fg: '#4A4EC4' },
  ink: '#1B1B1B', onInk: '#FFFFFF',
  secondary: '#5F5F5F', tertiary: '#00796B', tertiaryTint: { bg: '#DDF3EF', fg: '#00695C' },
  textPrimary: '#2B2B2B', textSecondary: '#5F5F5F', textTertiary: '#6B6B6B',
  success: '#1B7544', successTint: { bg: '#E6F6EC', fg: '#1B7544' },
  warning: '#9A5B00', warningTint: { bg: '#FFF3D6', fg: '#8A5200' },
  error: '#BC2F34', errorTint: { bg: '#FCE8E8', fg: '#A82226' },
  disabled: '#9E9E9E', track: '#E6E6E6', control: '#858585',
  ring: '#7CC243', streak: { bg: '#B9E063', fg: '#1B1B1B' }, moods: MOOD_GLOWS, onMood: '#1B1B1B',
  categories: {
      documents: { bg: '#E8ECF1', fg: '#475569' },
      videos: { bg: '#FCE9E4', fg: '#B4412A' },
      articles: { bg: '#DDF3EF', fg: '#00695C' },
      events: { bg: '#FFF3D6', fg: '#8A5200' },
      podcasts: { bg: '#EFE8FB', fg: '#6B3FB5' },
      messages: { bg: '#EBEBEB', fg: '#5F5F5F' },
      learning: { bg: '#E9EAFD', fg: '#4A4EC4' },
  },
};

export type Colors = typeof light;

export const dark: Colors = {
  isDark: true,
  background: '#121212', surface: '#1E1E1E', border: '#383838', inset: '#2A2A2A',
  primary: '#A5A9FF', onPrimary: '#1B1D5E', primaryTint: { bg: '#2A2B4A', fg: '#A5A9FF' },
  ink: '#EDEDED', onInk: '#151515',
  secondary: '#B0B0B0', tertiary: '#4DB6AC', tertiaryTint: { bg: '#16332F', fg: '#4DB6AC' },
  textPrimary: '#EDEDED', textSecondary: '#B0B0B0', textTertiary: '#9A9A9A',
  success: '#6CD29A', successTint: { bg: '#1F3A2B', fg: '#6CD29A' },
  warning: '#F2B84B', warningTint: { bg: '#3F3420', fg: '#F2B84B' },
  error: '#FF8A8E', errorTint: { bg: '#4A2A2B', fg: '#FF8A8E' },
  disabled: '#5C5C5C', track: '#333333', control: '#7D7D7D',
  ring: '#B9E063', streak: { bg: '#B9E063', fg: '#1B1B1B' }, moods: MOOD_GLOWS, onMood: '#1B1B1B',
  categories: {
      documents: { bg: '#262B33', fg: '#9FB0C4' },
      videos: { bg: '#3A2520', fg: '#F0907A' },
      articles: { bg: '#16332F', fg: '#4DB6AC' },
      events: { bg: '#3F3420', fg: '#F2B84B' },
      podcasts: { bg: '#2E2540', fg: '#C3A6F2' },
      messages: { bg: '#2A2A2A', fg: '#B0B0B0' },
      learning: { bg: '#2A2B4A', fg: '#A5A9FF' },
  },
};

/** 4-point spacing scale. */
export const spacing = { xs: 4, sm: 8, md: 12, lg: 16, xl: 24, xxl: 32 };

/** small: chips and badges, medium: inputs, large: cards, xl: sheets, pill: buttons and the bottom bar. */
export const radius = { small: 8, medium: 12, large: 20, xl: 28, pill: 999 };

export const iconSize = { inline: 18, standard: 24, feature: 32 };
