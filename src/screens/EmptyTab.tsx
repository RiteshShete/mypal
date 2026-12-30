import { useRoute } from '@react-navigation/native';
import { Linking, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Button } from '../components/Button.tsx';
import { Text } from '../components/Text.tsx';
import { tabs, type TabName } from '../navigation/tabs.ts';
import { iconSize, spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';

/** Stands in for a tab until its features are built (docs/REACT_NATIVE_MIGRATION.md, section 7). */
export function EmptyTab() {
  const c = useColors();
  const insets = useSafeAreaInsets();
  const name = useRoute().name as TabName;
  const { icon: Icon, empty } = tabs[name];
  return (
    <View style={[styles.screen, { backgroundColor: c.background, paddingTop: insets.top + spacing.lg, paddingLeft: insets.left + spacing.lg, paddingRight: insets.right + spacing.lg }]}>
      <Text variant="headline" accessibilityRole="header">{name}</Text>
      <View style={styles.middle}>
        <Icon size={iconSize.feature} color={c.textTertiary} />
        <Text color={c.textSecondary} style={styles.centred}>{empty}</Text>
        {name === 'You' && <Button title="Checks" onPress={() => { void Linking.openURL('mypal://checks'); }} />}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1 },
  middle: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: spacing.md, padding: spacing.xl },
  centred: { textAlign: 'center' },
});
