import { Text as RNText, type TextProps, type TextStyle } from 'react-native';
import { useColors } from '../theme/useColors.ts';

const style = (fontFamily: string, fontSize: number, lineHeight: number, tracking = 0): TextStyle => ({ fontFamily, fontSize, lineHeight, letterSpacing: fontSize * tracking });

/** Same scale as the Kotlin app: Oswald for headings, Pal Sans for reading, its condensed width for labels. */
export const type = {
  headline: style('Oswald-Light', 28, 34, -0.03),
  title: style('Oswald-Regular', 22, 28, -0.01),
  subtitle: style('PalSans-Medium', 16, 22),
  body: style('PalSans-Regular', 16, 24),
  bodySmall: style('PalSans-Regular', 14, 20),
  caption: style('PalSans-Regular', 12, 16),
  button: style('PalSansCondensed-Medium', 14, 20, 0.05),
  label: style('PalSansCondensed-Medium', 12, 16, 0.08),
};

export function Text({ variant = 'body', color, style: extra, ...rest }: TextProps & { variant?: keyof typeof type; color?: string }) {
  const c = useColors();
  return <RNText {...rest} style={[type[variant], { color: color ?? c.textPrimary }, extra]} />;
}
