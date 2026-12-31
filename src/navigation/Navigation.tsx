import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { DarkTheme, DefaultTheme, NavigationContainer, useIsFocused, type LinkingOptions, type NavigatorScreenParams } from '@react-navigation/native';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { Platform, StyleSheet, View } from 'react-native';
import { phone } from '../phone.ts';
import { AssistantScreen } from '../screens/AssistantScreen.tsx';
import { ChecksScreen } from '../screens/ChecksScreen.tsx';
import { EmptyTab } from '../screens/EmptyTab.tsx';
import { radius } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';
import { TabBar } from './TabBar.tsx';
import { tabNames, type TabName } from './tabs.ts';

type TabParams = Record<TabName, undefined>;
type RootParams = { Tabs: NavigatorScreenParams<TabParams> | undefined; Assistant: undefined; Checks: undefined };

const Tab = createBottomTabNavigator<TabParams>();
const Stack = createNativeStackNavigator<RootParams>();

/** Every place has a link (mypal://plan), so notifications, widgets and the assistant can open it exactly. */
const linking: LinkingOptions<RootParams> = {
  prefixes: ['mypal://'],
  ...(Platform.OS === 'ios' && { getInitialURL: () => phone.link() }),
  config: { initialRouteName: 'Tabs', screens: { Tabs: { screens: { Today: 'today', Plan: 'plan', Library: 'library', You: 'you' } }, Assistant: 'assistant', Checks: 'checks' } },
};

/** Back goes to Today first, then closes the app. Tabs stay alive, so nothing typed or scrolled is lost. */
function Tabs() {
  const focused = useIsFocused();
  return (
    // Android's screen reader would otherwise read the tab behind an open sheet; iPhone hides it by itself
    <View style={StyleSheet.absoluteFill} importantForAccessibility={focused ? 'auto' : 'no-hide-descendants'}>
      <Tab.Navigator backBehavior="firstRoute" tabBar={(p) => <TabBar {...p} />} screenOptions={{ headerShown: false }}>
        {tabNames.map((name) => <Tab.Screen key={name} name={name} component={EmptyTab} />)}
      </Tab.Navigator>
    </View>
  );
}

export function Navigation() {
  const c = useColors();
  const base = c.isDark ? DarkTheme : DefaultTheme;
  const theme = { ...base, colors: { ...base.colors, primary: c.primary, background: c.background, card: c.surface, text: c.textPrimary, border: c.border } };
  return (
    <NavigationContainer theme={theme} linking={linking}>
      <Stack.Navigator screenOptions={{ headerShown: false }}>
        <Stack.Screen name="Tabs" component={Tabs} options={{ title: 'myPal' /* on the iPhone's back button */ }} />
        <Stack.Screen name="Checks" component={ChecksScreen} options={{ headerShown: true }} />
        <Stack.Screen name="Assistant" component={AssistantScreen} options={{ presentation: 'formSheet', sheetAllowedDetents: [0.5, 1], sheetGrabberVisible: true, sheetCornerRadius: radius.xl, contentStyle: { backgroundColor: c.surface } }} />
      </Stack.Navigator>
    </NavigationContainer>
  );
}
