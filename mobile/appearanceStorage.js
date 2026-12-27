import * as SecureStore from 'expo-secure-store';
export const readAppearance=()=>SecureStore.getItemAsync('folio.appearance');
export const writeAppearance=value=>SecureStore.setItemAsync('folio.appearance',value);
