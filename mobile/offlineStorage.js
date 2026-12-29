import * as secure from 'expo-secure-store';
import {randomUUID} from 'expo-crypto';

// Commit the pointer only after every chunk is durable. A restart reads one complete generation.
export async function read(key) {
  const pointer=await secure.getItemAsync('offline.'+key);
  if (!pointer) return null;
  const meta=JSON.parse(pointer);
  let text='';
  for (let index=0;index<meta.count;index++) {
    const chunk=await secure.getItemAsync(meta.id+'.'+index);
    if (chunk===null) throw Error('The offline cache is incomplete. Reconnect before continuing.');
    text+=chunk;
  }
  return JSON.parse(text);
}
export async function write(key,value) {
  const pointerKey='offline.'+key;
  const previous=await secure.getItemAsync(pointerKey);
  const text=JSON.stringify(value).replace(/[\u007f-\uffff]/g,c=>'\\u'+c.charCodeAt(0).toString(16).padStart(4,'0'));
  const id='offline.'+randomUUID();
  const count=Math.ceil(text.length/1500);
  try {
    for (let index=0;index<count;index++)
      await secure.setItemAsync(id+'.'+index,text.slice(index*1500,(index+1)*1500));
    await secure.setItemAsync(pointerKey,JSON.stringify({id,count}));
  } catch(error) {
    for(let index=0;index<count;index++)
      await secure.deleteItemAsync(id+'.'+index).catch(()=>{});
    throw error;
  }
  if (previous) {
    const old=JSON.parse(previous);
    for(let index=0;index<old.count;index++)
      await secure.deleteItemAsync(old.id+'.'+index).catch(()=>{});
  }
}
export async function erase(key) {
  const pointerKey='offline.'+key;
  const pointer=await secure.getItemAsync(pointerKey);
  await secure.deleteItemAsync(pointerKey);
  if(!pointer)return;
  const meta=JSON.parse(pointer);
  if(!Number.isSafeInteger(meta.count) || meta.count<0 || meta.count>10000 || typeof meta.id!=='string')
    throw Error('Offline cache metadata is damaged. Clear app storage on this device.');
  for(let index=0;index<meta.count;index++)await secure.deleteItemAsync(meta.id+'.'+index);
}
