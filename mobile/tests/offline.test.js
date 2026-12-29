const {test}=require('node:test');
const assert=require('node:assert/strict');
const {OfflineLedger}=require('../offlineCore');

function fixture() {
  const records=new Map();
  const storage={
    async read(key){return structuredClone(records.get(key) || null);},
    async write(key,value){records.set(key,structuredClone(value));},
    async erase(key){records.delete(key);}
  };
  let owner='1', network=true, lostReply=false, reject=false, balance=10000;
  const posted=new Map();
  const api={
    async request(path){
      if(!network) throw Object.assign(Error('Offline'),{status:0});
      if(path==='profile') return {id:owner,onboarded:true,name:'Test',currency:'INR'};
      if(path==='profile/sessions') return [{id:'session',expiresAt:new Date(Date.now()+3600000).toISOString()}];
      return [];
    },
    async dashboard(){return {total:(balance/100).toFixed(2),accounts:[],recent:[]};},
    async record(session,payload){
      if(!network) throw Object.assign(Error('Offline'),{status:0});
      if(reject) throw Object.assign(Error('Account archived'),{status:409});
      if(!posted.has(payload.clientRequestId)) {
        posted.set(payload.clientRequestId,payload);
        balance-=Number(payload.amount)*100;
      }
      if(lostReply){lostReply=false;throw Object.assign(Error('Reply lost'),{status:0});}
    }
  };
  let chain=Promise.resolve();
  const exclusive=action=>{const next=chain.then(action);chain=next.catch(()=>{});return next;};
  return {storage,api,posted,make:()=>new OfflineLedger(storage,api,exclusive),
    network:value=>network=value,lose:()=>lostReply=true,reject:value=>reject=value,owner:value=>owner=value};
}
const payload=id=>({type:'EXPENSE',amount:'25.50',description:'Lunch',clientRequestId:id,
  sourceAccountId:'1',occurredAt:'2026-12-01T10:00:00.000Z'});

test('a saved queue survives a new instance and a lost server reply posts once',async()=>{
  const f=fixture(),session={sessionId:'session'},first=f.make();
  await first.connect(session);
  f.network(false);
  await first.enqueue('1',payload('once'));
  const restored=f.make();
  assert.equal((await restored.offline()).state.pending.length,1);
  f.network(true);f.lose();
  await assert.rejects(restored.sync('1',session),{status:0});
  assert.equal((await restored.read('1')).pending.length,1);
  const result=await restored.sync('1',session);
  assert.equal(f.posted.size,1);
  assert.equal(result.pending.length,0);
  assert.equal(result.dashboard.total,'74.50');
});

test('queue identity is immutable and account ownership is checked before upload',async()=>{
  const f=fixture(),ledger=f.make(),session={sessionId:'session'};
  await ledger.connect(session);
  await ledger.enqueue('1',payload('a'));
  await assert.rejects(ledger.enqueue('1',{...payload('a'),amount:'30.00'}),/saved details/);
  f.owner('2');
  await assert.rejects(ledger.sync('1',session),/original account/);
  assert.equal(f.posted.size,0);
  await ledger.connect(session);
  await assert.rejects(ledger.enqueue('1',payload('b')),/Sign in/);
  assert.equal((await ledger.read('1')).pending.length,1);
  assert.equal((await ledger.read('2')).pending.length,0);
});

test('rejected entries stay visible and stop later entries until resolved',async()=>{
  const f=fixture(),ledger=f.make(),session={sessionId:'session'};
  await ledger.connect(session);
  await Promise.all(['a','b'].map(id=>ledger.enqueue('1',payload(id))));
  f.reject(true);
  let result=await ledger.sync('1',session);
  assert.equal(result.pending[0].status,'blocked');
  f.reject(false);
  result=await ledger.sync('1',session);
  assert.equal(f.posted.size,0);
  await assert.rejects(ledger.resolve('1','b',true),/Only a rejected/);
  await ledger.resolve('1','a',true);
  result=await ledger.sync('1',session);
  assert.equal(f.posted.size,1);
  assert.equal(result.pending.length,0);
});

test('expired or signed-out offline access cannot open a saved ledger',async()=>{
  const f=fixture(),ledger=f.make();
  await ledger.connect({sessionId:'session'});
  const hint=await f.storage.read('active');
  await f.storage.write('active',{...hint,expiresAt:'2000-01-01T00:00:00Z'});
  assert.equal(await ledger.offline(),null);
  await ledger.forget();
  assert.equal(await ledger.offline(),null);
});
test('deleting an account purges its saved ledger and active device hint',async()=>{
  const f=fixture(),ledger=f.make();
  await ledger.connect({sessionId:'session'});
  await ledger.enqueue('1',payload('queued'));
  await ledger.purge('1');
  assert.equal(await f.storage.read('active'),null);
  assert.equal(await ledger.read('1'),null);
  assert.equal(await ledger.offline(),null);
});

test('native snapshot commits survive interrupted writes and preserve Unicode',async()=>{
  const fs=require('node:fs');
  const vm=require('node:vm');
  const babel=require('@babel/core');
  const values=new Map();
  let remaining=Infinity;
  const secure={
    async getItemAsync(key){return values.get(key) ?? null;},
    async setItemAsync(key,value){
      if(--remaining<0) throw Error('Storage full');
      values.set(key,value);
    },
    async deleteItemAsync(key){values.delete(key);}
  };
  const source=fs.readFileSync(require.resolve('../offlineStorage.js'),'utf8');
  const code=babel.transformSync(source,{configFile:false,babelrc:false,plugins:['@babel/plugin-transform-modules-commonjs']}).code;
  const exports={};
  vm.runInNewContext(code,{exports,require:name=>name==='expo-secure-store'?secure:{randomUUID:require('node:crypto').randomUUID}});
  const initial={description:'Lunch ₹25.50',note:'界'.repeat(1500)};
  await exports.write('owner.1',initial);
  assert.equal((await exports.read('owner.1')).note,initial.note);
  remaining=1;
  await assert.rejects(exports.write('owner.1',{note:'B'.repeat(5000)}),/Storage full/);
  assert.equal((await exports.read('owner.1')).description,'Lunch ₹25.50');
  await exports.erase('owner.1');
  assert.equal(await exports.read('owner.1'),null);
  assert.equal(values.size,0);
});
