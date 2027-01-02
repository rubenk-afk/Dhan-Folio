const {test}=require('node:test');
const assert=require('node:assert/strict');
const {OfflineLedger}=require('../offlineCore');

function fixture(options={}){
  const values=new Map();
  const storage={read:async key=>structuredClone(values.get(key)||null),
    write:async(key,value)=>values.set(key,structuredClone(value))};
  let online=true,sessionValid=true,lost=false,owner=1,balance=90;
  let accountCurrency=options.foreign?'USD':'INR';
  let row={id:7,revision:0,type:options.type||'EXPENSE',amount:10,exactAmount:'10.00',description:'Groceries',
    sourceAccountId:options.type==='INCOME'?null:1,destinationAccountId:options.type==='INCOME'?1:null,paymentSource:'MANUAL',
    ...(options.foreign?{nativeAmount:2,exactNativeAmount:'2.00',nativeCurrency:'USD',amount:80.25,
      exactAmount:'80.25',ledgerPerNative:'40.125',conversionDate:'2026-12-15',
      occurredAt:'2026-12-16T10:00:00Z'}:{})};
  let trash=null,lastKey=null,lastBody=null,calls=0;
  const failure=(status,message)=>Object.assign(Error(message),{status});
  const api={
    async request(path,session,payload,method){
      if(!online) throw failure(0,'Offline');
      if(path==='profile')return {id:owner,onboarded:true,currency:'INR'};
      if(path==='profile/sessions')return sessionValid?[{id:'session',expiresAt:new Date(Date.now()+3600000).toISOString()}]:[];
      if(path==='categories')return [];
      if(path==='accounts')return [{id:1,currency:accountCurrency,type:'BANK',archived:false}];
      if(path==='transactions')return row?[structuredClone(row)]:[];
      if(path==='transactions/trash')return trash?[structuredClone(trash)]:[];
      if(path==='transactions/7' && !method){if(!row)throw failure(404,'Missing');return structuredClone(row);}
      if(!path.startsWith('transactions/7'))throw Error('Unexpected '+path);
      calls++;
      if(payload.clientOperationId===lastKey){
        if(JSON.stringify(payload)!==lastBody)throw failure(409,'Key reused');
      }else if(path.endsWith('/financial')){
        if(!row || row.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=Number(row.nativeAmount||row.amount)-Number(payload.amount);
        row={...row,revision:row.revision+1,amount:Number(payload.amount),exactAmount:payload.amount,
          description:payload.description,sourceAccountId:payload.sourceAccountId};
      }else if(path.endsWith('/foreign-financial')){
        if(!row || row.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=(row.type==='INCOME'?1:-1)*(Number(payload.nativeAmount)-Number(row.nativeAmount));
        row={...row,revision:row.revision+1,nativeAmount:Number(payload.nativeAmount),
          exactNativeAmount:payload.nativeAmount,amount:Number(payload.amount),exactAmount:payload.amount,
          ledgerPerNative:payload.ledgerPerNative,conversionDate:payload.conversionDate};
      }else if(method==='DELETE'){
        if(!row || row.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=(row.type==='INCOME'?-1:1)*Number(row.nativeAmount||row.amount);
        trash={...row,revision:row.revision+1,deletedAt:new Date().toISOString()};row=null;
      }else if(path.endsWith('/restore')){
        if(!trash || trash.revision!==payload.expectedRevision)throw failure(409,'Changed on another device');
        balance+=(trash.type==='INCOME'?1:-1)*Number(trash.nativeAmount||trash.amount);
        row={...trash,revision:trash.revision+1,deletedAt:null};trash=null;
      }
      lastKey=payload.clientOperationId;lastBody=JSON.stringify(payload);
      if(lost){lost=false;throw failure(0,'Reply lost');}
      return null;
    },
    async dashboard(){if(!online)throw failure(0,'Offline');return {total:String(balance),
      accounts:[{id:'1',currency:accountCurrency,type:'BANK',archived:false}],recent:[]};},
    async record(){throw Error('Not used');}
  };
  let chain=Promise.resolve();
  const exclusive=action=>{const next=chain.then(action);chain=next.catch(()=>{});return next;};
  return {make:()=>new OfflineLedger(storage,api,exclusive),storage,api,
    online:value=>online=value,lose:()=>lost=true,sessionValid:value=>sessionValid=value,
    changeServer:()=>{row={...row,revision:row.revision+1,description:'Other device edit'};},
    linked:()=>{row={...row,paymentSource:'UPI'};},owner:value=>owner=value,
    changeCurrency:value=>{accountCurrency=value;},
    get:()=>({balance,row,trash,calls})};
}
const edit=(revision=0,key='edit-1')=>({kind:'edit',id:7,payload:{expectedRevision:revision,
  clientOperationId:key,amount:'15.00',description:'Revised groceries',sourceAccountId:1,
  destinationAccountId:null,occurredAt:null,merchant:null,note:null}});
const trash=revision=>({kind:'trash',id:7,payload:{expectedRevision:revision,clientOperationId:'trash-1'}});
const restore=revision=>({kind:'restore',id:7,payload:{expectedRevision:revision,clientOperationId:'restore-1'}});
const foreignEdit=(revision=0,key='fx-edit-1')=>({kind:'foreign-edit',id:7,payload:{expectedRevision:revision,
  clientOperationId:key,accountId:1,nativeAmount:'3.00',amount:'120.38',
  ledgerPerNative:'40.125',conversionDate:'2026-12-15'}});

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

test('foreign manual trash and restore survive restart and replay using exact native movements',async()=>{
  const f=fixture({foreign:true}),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  f.online(false);await ledger.enqueueMutation(1,trash(0));
  assert.equal((await f.make().offline()).state.pending[0].foreign.nativeAmount,'2.00');
  f.online(true);f.lose();await assert.rejects(f.make().sync(1,session),{status:0});
  assert.equal(f.get().balance,92);
  await f.make().sync(1,session);assert.equal(f.get().balance,92);
  f.online(false);await f.make().enqueueMutation(1,restore(1));f.online(true);
  await f.make().sync(1,session);
  assert.equal(f.get().balance,90);assert.equal(f.get().row.revision,2);
  assert.equal((await f.make().read(1)).pending.length,0);
});

test('foreign income trash and restore reverse the credit in native currency',async()=>{
  const f=fixture({foreign:true,type:'INCOME'}),session={sessionId:'session'},ledger=f.make();
  await ledger.connect(session);
  await ledger.enqueueMutation(1,trash(0));await ledger.sync(1,session);
  assert.equal(f.get().balance,88);
  await ledger.enqueueMutation(1,restore(1));await ledger.sync(1,session);
  assert.equal(f.get().balance,90);
});

test('foreign queued operations block changed account currency and linked entries',async()=>{
  const f=fixture({foreign:true}),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  await assert.rejects(ledger.enqueueMutation(1,edit()),/online review/);
  f.linked();await ledger.connect(session);
  await assert.rejects(ledger.enqueueMutation(1,trash(0)),/manual transactions/);
  const fresh=fixture({foreign:true}),queued=fresh.make();await queued.connect(session);
  await queued.enqueueMutation(1,trash(0));fresh.changeCurrency('EUR');
  const result=await queued.sync(1,session);
  assert.equal(result.pending[0].status,'blocked');assert.equal(result.pending[0].code,409);
  assert.equal(fresh.get().balance,90);
  await assert.rejects(queued.resolve(1,'trash-1',false),/new change/);
});

test('reviewed foreign edit survives restart and lost reply without duplicate native debit',async()=>{
  const f=fixture({foreign:true}),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  f.online(false);await ledger.enqueueMutation(1,foreignEdit());
  assert.equal((await f.make().offline()).state.pending[0].foreign.nativeAmount,'2.00');
  f.online(true);f.lose();await assert.rejects(f.make().sync(1,session),{status:0});
  assert.equal(f.get().balance,89);
  const saved=await f.make().sync(1,session);
  assert.equal(saved.pending.length,0);assert.equal(f.get().balance,89);
  assert.equal(saved.transactions[0].exactAmount,'120.38');
  assert.equal(f.get().calls,2);
});

test('foreign edit rejects invalid rate, changed currency and stale revision',async()=>{
  const f=fixture({foreign:true}),session={sessionId:'session'},ledger=f.make();await ledger.connect(session);
  await assert.rejects(ledger.enqueueMutation(1,{...foreignEdit(),payload:{...foreignEdit().payload,
    amount:'120.39'}}),/reporting amount/);
  await assert.rejects(ledger.enqueueMutation(1,{...foreignEdit(),payload:{...foreignEdit().payload,
    conversionDate:'2027-01-01'}}),/rate date/);
  await ledger.enqueueMutation(1,foreignEdit());f.changeCurrency('EUR');
  let result=await ledger.sync(1,session);
  assert.equal(result.pending[0].code,409);assert.equal(f.get().balance,90);
  await ledger.resolve(1,'fx-edit-1',true);
  f.changeCurrency('USD');await ledger.connect(session);
  await ledger.enqueueMutation(1,foreignEdit(0,'fx-edit-2'));f.changeServer();
  result=await ledger.sync(1,session);
  assert.equal(result.pending[0].code,409);assert.equal(f.get().balance,90);
});
