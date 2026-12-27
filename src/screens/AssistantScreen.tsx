import { useNavigation } from '@react-navigation/native';
import { Pressable, StyleSheet, View } from 'react-native';
import { Text } from '../components/Text.tsx';
import { radius, spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';

/** Speaking and asking arrive with step 8 of the build plan. */
export function AssistantScreen() {
  const c = useColors();
  const navigation = useNavigation();
  return (
    <View style={styles.sheet}>
      <Text variant="headline" accessibilityRole="header">Assistant</Text>
      <Text color={c.textSecondary}>You will be able to speak or type here, to get something done or ask a question.</Text>
      <Pressable accessibilityRole="button" onPress={() => navigation.goBack()} style={[styles.close, { borderColor: c.control }]}>
        <Text variant="button">Close</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  sheet: { padding: spacing.xl, gap: spacing.md },
  close: { alignSelf: 'flex-start', minHeight: 48, justifyContent: 'center', paddingHorizontal: spacing.xl, borderWidth: 1, borderRadius: radius.pill },
});
