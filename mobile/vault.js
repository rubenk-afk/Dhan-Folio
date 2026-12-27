const store=require('expo-secure-store');
const bio=require('expo-local-authentication');
exports.client=require('react-native').Platform.OS;
exports.read=()=>store.getItemAsync('folio.refresh');
exports.save=value=>value?store.setItemAsync('folio.refresh',value):store.deleteItemAsync('folio.refresh');
exports.locked=async()=>await store.getItemAsync('folio.lock')==='yes';
exports.unlock=async()=> (await bio.authenticateAsync({promptMessage:'Unlock Dhan Folio',disableDeviceFallback:true})).success;
exports.toggle=async enabled=>{
  if(enabled && (!await bio.isEnrolledAsync() || !await exports.unlock())) throw Error('Enroll and verify a biometric first.');
  await store.setItemAsync('folio.lock',enabled?'yes':'no');
};
