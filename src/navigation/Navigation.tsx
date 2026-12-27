import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { DarkTheme, DefaultTheme, NavigationContainer, type LinkingOptions, type NavigatorScreenParams } from '@react-navigation/native';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { AssistantScreen } from '../screens/AssistantScreen.tsx';
import { EmptyTab } from '../screens/EmptyTab.tsx';
import { radius } from '../theme/tokens.ts';
import { useColors } from '../theme/useColors.ts';
import { TabBar } from './TabBar.tsx';
import { tabNames, type TabName } from './tabs.ts';

type TabParams = Record<TabName, undefined>;
type RootParams = { Tabs: NavigatorScreenParams<TabParams> | undefined; Assistant: undefined };

const Tab = createBottomTabNavigator<TabParams>();
const Stack = createNativeStackNavigator<RootParams>();

/** Every place has a link (mypal://plan), so notifications, widgets and the assistant can open it exactly. */
const linking: LinkingOptions<RootParams> = {
  prefixes: ['mypal://'],
  config: { initialRouteName: 'Tabs', screens: { Tabs: { screens: { Today: 'today', Plan: 'plan', Library: 'library', You: 'you' } }, Assistant: 'assistant' } },
};

/** Back goes to Today first, then closes the app. Tabs stay alive, so nothing typed or scrolled is lost. */
const Tabs = () => (
  <Tab.Navigator backBehavior="firstRoute" tabBar={(p) => <TabBar {...p} />} screenOptions={{ headerShown: false }}>
    {tabNames.map((name) => <Tab.Screen key={name} name={name} component={EmptyTab} />)}
  </Tab.Navigator>
);

export function Navigation() {
  const c = useColors();
  const base = c.isDark ? DarkTheme : DefaultTheme;
  const theme = { ...base, colors: { ...base.colors, primary: c.primary, background: c.background, card: c.surface, text: c.textPrimary, border: c.border } };
  return (
    <NavigationContainer theme={theme} linking={linking}>
      <Stack.Navigator screenOptions={{ headerShown: false }}>
        <Stack.Screen name="Tabs" component={Tabs} />
        <Stack.Screen name="Assistant" component={AssistantScreen} options={{ presentation: 'formSheet', sheetAllowedDetents: [0.5, 1], sheetGrabberVisible: true, sheetCornerRadius: radius.xl, contentStyle: { backgroundColor: c.surface } }} />
      </Stack.Navigator>
    </NavigationContainer>
  );
}
