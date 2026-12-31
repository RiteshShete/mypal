import { requireNativeModule, requireOptionalNativeModule, type NativeModule } from 'expo';
import { PermissionsAndroid, Platform } from 'react-native';

/** What only the phone can do. Same functions in Swift and Kotlin: modules/phone. */
declare class PalPhone extends NativeModule<{ tap: () => void }> {
  /** Where app.db lives. On Android it is the folder the Kotlin app used, so an update finds its data. */
  readonly databaseFolder: string;
  /** Where the widgets, notification buttons and share screen leave their files, as a link (file:///...). */
  readonly sharedFolder: string;
  /** Only on iPhone. */
  askPermission(): Promise<boolean>;
  /** Only on iPhone: the last link that opened myPal, also if it came before myPal was listening. */
  link(): string | null;
  plan(reminders: string): Promise<void>;
  showToday(moments: string): Promise<void>;
}

export const phone = requireNativeModule<PalPhone>('PalPhone');

/** The AI on the phone; null on iPhone, where its engine comes later. Fails with words if the model isn't installed. Kotlin: modules/ai. */
export const ai = requireOptionalNativeModule<{ ask(system: string, question: string): Promise<string> }>('PalAi');

/** Asks once whether reminders may be shown; afterwards the phone answers by itself. Before Android 13 there is no question. */
export const askForReminders = async () =>
  Platform.OS === 'ios' ? phone.askPermission() : Number(Platform.Version) < 33 || (await PermissionsAndroid.request('android.permission.POST_NOTIFICATIONS')) === 'granted';
