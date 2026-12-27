import * as SecureStore from 'expo-secure-store';
const key=sessionId=>'folio.handoff.'+String(sessionId).replace(/[^a-zA-Z0-9-]/g,'');
export async function readHandoff(sessionId){const value=await SecureStore.getItemAsync(key(sessionId));return value?JSON.parse(value):null;}
export async function writeHandoff(sessionId,value){await SecureStore.setItemAsync(key(sessionId),JSON.stringify(value));}
export async function clearHandoff(sessionId){await SecureStore.deleteItemAsync(key(sessionId));}
