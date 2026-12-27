import {Platform} from 'react-native';
import * as storage from './offlineStorage';
import * as api from './api';
import {OfflineLedger} from './offlineCore';
let chain=Promise.resolve();
function exclusive(action) {
  if(Platform.OS==='web' && !globalThis.navigator?.locks)
    return Promise.reject(Error('Offline transactions require a browser with Web Locks support.'));
  const execute=()=>globalThis.navigator?.locks ?
    navigator.locks.request('dhan-offline-ledger',action) : action();
  const result=chain.then(execute);
  chain=result.catch(()=>{});
  return result;
}
export default new OfflineLedger(storage,api,exclusive);
