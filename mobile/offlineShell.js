import {Platform} from 'react-native';
export async function prepareOfflineShell() {
  if(Platform.OS!=='web' || !globalThis.navigator?.serviceWorker) return;
  if(['10','11'].includes(process.env.EXPO_PUBLIC_LESSON)) {
    await navigator.serviceWorker.register('/offline-worker.js');
    await navigator.serviceWorker.ready;
  }
}
