import { useColorScheme } from 'react-native';
import { dark, light, type Colors } from './tokens.ts';

/** Follows the phone. The user's own light or dark choice joins here with Settings. */
export const useColors = (): Colors => (useColorScheme() === 'dark' ? dark : light);
