const {test}=require('node:test');
const assert=require('node:assert/strict');
const {OfflineLedger}=require('../offlineCore');

function fixture(){
  const values=new Map();
  const storage={read:async key=>structuredClone(values.get(key)||null),
    write:async(key,value)=>values.set(key,structuredClone(value))};
  let online=true,sessionValid=true,lost=false,owner=1,balance=90;
  let row={id:7,revision:0,type:'EXPENSE',amount:10,exactAmount:'10.00',description:'Groceries',
    sourceAccountId:1,destinationAccountId:null,paymentSource:'MANUAL'};
  let trash=null,lastKey=null,lastBody=null,calls=0;
  const failure=(status,message)=>Object.assign(Error(message),{status});
  const api={
    async request(path,session,payload,method){
      if(!online) throw failure(0,'Offline');
      if(path==='profile')return {id:owner,onboarded:true};
      if(path==='profile/sessions')return sessionValid?[{id:'session',expiresAt:new Date(Date.now()+3600000).toISOString()}]:[];
      if(path==='categories')return [];
      if(path==='transactions')return row?[structuredClone(row)]:[];
      if(path==='transactions/trash')return trash?[structuredClone(trash)]:[];
      if(path==='transactions/7' && !method){if(!row)throw failure(404,'Missing');return structuredClone(row);}
      if(!path.startsWith('transactions/7'))throw Error('Unexpected '+path);
      calls++;
      if(payload.clientOperationId===lastKey){
        if(JSON.stringify(payload)!==lastBody)throw failure(409,'Key reused');
      }else if(path.endsWith('/financial')){
        if(!row || row.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=Number(row.amount)-Number(payload.amount);
        row={...row,revision:row.revision+1,amount:Number(payload.amount),exactAmount:payload.amount,
          description:payload.description,sourceAccountId:payload.sourceAccountId};
      }else if(method==='DELETE'){
        if(!row || row.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=Number(row.amount);
        trash={id:row.id,revision:row.revision+1,amount:row.amount,description:row.description,
          type:row.type,deletedAt:new Date().toISOString()};row=null;
      }else if(path.endsWith('/restore')){
        if(!trash || trash.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance-=Number(trash.amount);
        row={id:trash.id,revision:trash.revision+1,amount:trash.amount,exactAmount:String(trash.amount),
          description:trash.description,type:trash.type,sourceAccountId:1,paymentSource:'MANUAL'};trash=null;
      }
      lastKey=payload.clientOperationId;lastBody=JSON.stringify(payload);
      if(lost){lost=false;throw failure(0,'Reply lost');}
      return null;
    },
    async dashboard(){if(!online)throw failure(0,'Offline');return {total:String(balance),accounts:[],recent:[]};},
    async record(){throw Error('Not used');}
  };
  let chain=Promise.resolve();
  const exclusive=action=>{const next=chain.then(action);chain=next.catch(()=>{});return next;};
  return {make:()=>new OfflineLedger(storage,api,exclusive),storage,api,
    online:value=>online=value,lose:()=>lost=true,sessionValid:value=>sessionValid=value,
    changeServer:()=>{row={...row,revision:row.revision+1,description:'Other device edit'};},
    linked:()=>{row={...row,paymentSource:'UPI'};},owner:value=>owner=value,
    get:()=>({balance,row,trash,calls})};
}
const edit=(revision=0,key='edit-1')=>({kind:'edit',id:7,payload:{expectedRevision:revision,
  clientOperationId:key,amount:'15.00',description:'Revised groceries',sourceAccountId:1,
  destinationAccountId:null,occurredAt:null,merchant:null,note:null}});
const trash=revision=>({kind:'trash',id:7,payload:{expectedRevision:revision,clientOperationId:'trash-1'}});
const restore=revision=>({kind:'restore',id:7,payload:{expectedRevision:revision,clientOperationId:'restore-1'}});

test('offline edit survives restart and lost reply without a second debit',async()=>{
  const f=fixture(),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  f.online(false);await ledger.enqueueMutation(1,edit());
  assert.equal(f.get().balance,90);
  assert.equal((await f.make().offline()).state.pending.length,1);
  f.online(true);f.lose();
  await assert.rejects(f.make().sync(1,session),{status:0});
  assert.equal(f.get().balance,85);
  const saved=await f.make().sync(1,session);
  assert.equal(saved.pending.length,0);assert.equal(saved.transactions[0].revision,1);
  assert.equal(f.get().balance,85);assert.equal(f.get().calls,2);
});

test('cross-device revision conflict blocks queue and never overwrites the server',async()=>{
  const f=fixture(),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  await ledger.enqueueMutation(1,edit());f.changeServer();
  const result=await ledger.sync(1,session);
  assert.equal(result.pending[0].status,'blocked');assert.equal(result.pending[0].code,409);
  assert.equal(result.pending[0].latest.description,'Other device edit');
  assert.equal(f.get().balance,90);
  await assert.rejects(ledger.resolve(1,'edit-1',false),/new change/);
  await ledger.resolve(1,'edit-1',true);
  assert.equal((await ledger.sync(1,session)).transactions[0].revision,1);
});

test('a newer online list is saved before its edit can enter the offline queue',async()=>{
  const f=fixture(),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  f.changeServer();
  await ledger.cacheTransactions(1,false,await f.api.request('transactions',session));
  f.online(false);
  await ledger.enqueueMutation(1,edit(1,'edit-2'));
  assert.equal((await ledger.read(1)).pending[0].payload.expectedRevision,1);
});

test('offline trash and restore reverse and reapply a balance once',async()=>{
  const f=fixture(),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  f.online(false);await ledger.enqueueMutation(1,trash(0));f.online(true);f.lose();
  await assert.rejects(ledger.sync(1,session),{status:0});
  assert.equal(f.get().balance,100);
  await ledger.sync(1,session);assert.equal(f.get().balance,100);
  f.online(false);await ledger.enqueueMutation(1,restore(1));f.online(true);
  const result=await ledger.sync(1,session);
  assert.equal(result.transactions[0].revision,2);
  assert.equal(f.get().balance,90);assert.equal(result.pending.length,0);
});

test('offline corrections reject linked records, stale snapshots and expired sessions',async()=>{
  const f=fixture(),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  await assert.rejects(ledger.enqueueMutation(1,edit(1)),/saved snapshot/);
  f.linked();await ledger.connect(session);
  await assert.rejects(ledger.enqueueMutation(1,trash(0)),/manual transactions/);
  f.sessionValid(false);
  await assert.rejects(ledger.sync(1,session),{status:401});
  await f.storage.write('active',{owner:1,sessionId:'session',expiresAt:'2000-01-01T00:00:00Z'});
  await assert.rejects(ledger.enqueueMutation(1,edit()),/Sign in online/);
});
