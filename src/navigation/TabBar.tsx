import type { BottomTabBarProps } from '@react-navigation/bottom-tabs';
import { Mic } from 'lucide-react-native';
import { Pressable, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Text } from '../components/Text.tsx';
import { iconSize, radius, spacing } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';
import { tabs, type TabName } from './tabs.ts';

/** The floating bar with four labelled tabs, and the assistant button beside it on every tab. */
export function TabBar({ state, navigation }: BottomTabBarProps) {
  const c = useColors();
  const insets = useSafeAreaInsets();
  return (
    <View style={[styles.row, { paddingBottom: insets.bottom + spacing.sm, paddingLeft: insets.left + spacing.lg, paddingRight: insets.right + spacing.lg, backgroundColor: c.background }]}>
      <View accessibilityRole="tablist" style={[styles.bar, styles.shadow, { backgroundColor: c.surface, borderColor: c.border }]}>
        {state.routes.map((route, i) => {
          const selected = i === state.index;
          const { icon: Icon } = tabs[route.name as TabName];
          const color = selected ? c.primaryTint.fg : c.textSecondary;
          return (
            <Pressable
              key={route.key}
              accessibilityRole="tab"
              accessibilityState={{ selected }}
              accessibilityLabel={route.name}
              style={[styles.tab, selected && { backgroundColor: c.primaryTint.bg }]}
              onPress={() => {
                const event = navigation.emit({ type: 'tabPress', target: route.key, canPreventDefault: true });
                if (!selected && !event.defaultPrevented) navigation.navigate(route.name);
              }}
            >
              <Icon size={iconSize.standard} color={color} />
              {/* the bar has a fixed width, so its labels stop growing before they are cut off */}
              <Text variant="label" color={color} numberOfLines={1} maxFontSizeMultiplier={1.3}>{route.name}</Text>
            </Pressable>
          );
        })}
      </View>
      <Pressable accessibilityRole="button" accessibilityLabel="Assistant" accessibilityHint="Speak or type" style={[styles.assistant, styles.shadow, { backgroundColor: c.ink }]} onPress={() => navigation.navigate('Assistant')}>
        <Mic size={iconSize.standard} color={c.onInk} />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, paddingTop: spacing.sm },
  bar: { flex: 1, flexDirection: 'row', padding: spacing.xs, borderWidth: 1, borderRadius: radius.pill },
  tab: { flex: 1, minHeight: 56, alignItems: 'center', justifyContent: 'center', borderRadius: radius.pill },
  assistant: { width: 56, height: 56, borderRadius: 28, alignItems: 'center', justifyContent: 'center' },
  shadow: { boxShadow: '0 2px 6px rgba(0, 0, 0, 0.15)' },
});
