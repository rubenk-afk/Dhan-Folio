let database;
function open() {
  if (!database) database = new Promise((resolve,reject) => {
    const request=indexedDB.open('dhan-offline-v1',1);
    request.onupgradeneeded=()=>request.result.createObjectStore('records');
    request.onsuccess=()=>resolve(request.result);
    request.onerror=()=>reject(request.error);
  });
  return database;
}
export async function read(key) {
  const db=await open();
  return new Promise((resolve,reject)=>{
    const request=db.transaction('records').objectStore('records').get(key);
    request.onsuccess=()=>resolve(request.result || null);
    request.onerror=()=>reject(request.error);
  });
}
export async function write(key,value) {
  const db=await open();
  return new Promise((resolve,reject)=>{
    const tx=db.transaction('records','readwrite');
    tx.objectStore('records').put(value,key);
    tx.oncomplete=()=>resolve();
    tx.onerror=()=>reject(tx.error);
    tx.onabort=()=>reject(tx.error || Error('Local save was interrupted.'));
  });
}
