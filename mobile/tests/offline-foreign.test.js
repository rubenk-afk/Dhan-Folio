const test=require('node:test');const assert=require('node:assert/strict');
const {OfflineLedger}=require('../offlineCore');
function fixture(){
  const data=new Map(),posted=new Map();let currency='USD',network=true,replyLost=false;
  const storage={read:async key=>structuredClone(data.get(key)||null),
    write:async(key,value)=>data.set(key,structuredClone(value)),erase:async key=>data.delete(key)};
  const account=()=>({id:7,currency,archived:false,type:'BANK',exactBalance:'10.00'});
  const api={request:async path=>{
    if(!network)throw Object.assign(Error('Offline'),{status:0});
    if(path==='profile')return {id:1,onboarded:true,currency:'INR'};
    if(path==='profile/sessions')return [{id:'device',expiresAt:new Date(Date.now()+3600000).toISOString()}];
    if(path==='accounts')return [account()];return [];
  },dashboard:async()=>({accounts:[account()],recent:[]}),
  record:async(_session,payload)=>{if(!network)throw Object.assign(Error('Offline'),{status:0});
    posted.set(payload.clientRequestId,payload);
    if(replyLost){replyLost=false;throw Object.assign(Error('Lost reply'),{status:0});}}};
  const ledger=()=>new OfflineLedger(storage,api,action=>action());
  return {ledger,posted,currency:value=>currency=value,network:value=>network=value,lose:()=>replyLost=true,storage};
}
const payload=(key='fx-1')=>({type:'EXPENSE',description:'Fictional foreign tea',amount:'160.50',
  nativeAmount:'2.00',ledgerPerNative:'80.25',conversionDate:'2026-12-01',
  occurredAt:'2026-12-01T10:00:00Z',sourceAccountId:7,clientRequestId:key});
test('foreign snapshot survives restart and lost reply with one stable request',async()=>{
  const f=fixture(),session={sessionId:'device'};await f.ledger().connect(session);
  f.network(false);await f.ledger().enqueue(1,payload());
  assert.equal((await f.ledger().offline()).state.pending[0].foreign.currency,'USD');
  f.network(true);f.lose();await assert.rejects(f.ledger().sync(1,session),{status:0});
  await f.ledger().sync(1,session);assert.equal(f.posted.size,1);
  assert.equal((await f.ledger().read(1)).pending.length,0);
});
test('invalid rate and changed foreign account block before posting',async()=>{
  const f=fixture(),session={sessionId:'device'};await f.ledger().connect(session);
  await assert.rejects(f.ledger().enqueue(1,{...payload(),amount:'160.51'}),/Reporting amount/);
  await assert.rejects(f.ledger().enqueue(1,{...payload(),ledgerPerNative:''}),/explicit rate/);
  await f.ledger().enqueue(1,payload());f.currency('EUR');
  const result=await f.ledger().sync(1,session);
  assert.equal(result.pending[0].status,'blocked');assert.equal(result.pending[0].code,409);
  await assert.rejects(f.ledger().resolve(1,'fx-1',false),/cannot overwrite/);
  assert.equal(f.posted.size,0);
});
test('expired device session refuses a new foreign queue entry',async()=>{
  const f=fixture();await f.ledger().connect({sessionId:'device'});
  const active=await f.storage.read('active');
  await f.storage.write('active',{...active,expiresAt:'2000-01-01T00:00:00Z'});
  await assert.rejects(f.ledger().enqueue(1,payload()),/Sign in online/);
  assert.equal(f.posted.size,0);
});
