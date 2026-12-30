import { useNavigation } from '@react-navigation/native';
import { StyleSheet, View } from 'react-native';
import { Button } from '../components/Button.tsx';
import { Text } from '../components/Text.tsx';
import { spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';

/** Speaking and asking arrive with step 8 of the build plan. */
export function AssistantScreen() {
  const c = useColors();
  const navigation = useNavigation();
  return (
    <View style={styles.sheet}>
      <Text variant="headline" accessibilityRole="header">Assistant</Text>
      <Text color={c.textSecondary}>You will be able to speak or type here, to get something done or ask a question.</Text>
      <Button title="Close" onPress={() => navigation.goBack()} />
    </View>
  );
}

const styles = StyleSheet.create({ sheet: { padding: spacing.xl, gap: spacing.md } });
