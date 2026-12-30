import { StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Text } from '../components/Text.tsx';
import { spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';

/** Shown instead of the app when its data can't be opened. */
export function ProblemScreen({ problem }: { problem: string }) {
  const c = useColors();
  const insets = useSafeAreaInsets();
  return (
    <View style={[styles.screen, { backgroundColor: c.background, paddingTop: insets.top + spacing.xxl }]}>
      <Text variant="headline" accessibilityRole="header">myPal can't open your data</Text>
      <Text>Nothing was deleted. Close myPal and open it again. If this stays, don't uninstall it, because that would delete your data. Send us this message instead:</Text>
      <Text selectable color={c.textSecondary}>{problem}</Text>
    </View>
  );
}

const styles = StyleSheet.create({ screen: { flex: 1, paddingHorizontal: spacing.xl, gap: spacing.md } });
