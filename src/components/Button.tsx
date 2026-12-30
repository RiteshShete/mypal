import { Pressable, StyleSheet } from 'react-native';
import { radius, spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';
import { Text } from './Text.tsx';

export function Button({ title, onPress }: { title: string; onPress: () => void }) {
  const c = useColors();
  return (
    <Pressable accessibilityRole="button" onPress={onPress} style={[styles.button, { borderColor: c.control }]}>
      <Text variant="button">{title}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { alignSelf: 'flex-start', minHeight: 48, justifyContent: 'center', paddingHorizontal: spacing.xl, borderWidth: 1, borderRadius: radius.pill },
});
