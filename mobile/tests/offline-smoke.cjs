// Only for the isolated, locally launched Lesson 10 lab. All destinations are fictional.
process.env.EXPO_PUBLIC_API_URL = 'http://127.0.0.1:8092';
const api = require('../api');
const assert = require('node:assert/strict');
const mail = 'http://127.0.0.1:8025/api/v1/';
const email = crypto.randomUUID()+'@example.invalid';
const password = crypto.randomUUID();

async function readCode(exclude) {
  for (let i=0;i<30;i++) {
    const list = await (await fetch(mail+'messages')).json();
    const message = list.messages.find(m=>m.ID!==exclude && m.To.some(to=>to.Address===email));
    if (message) {
      const full = await (await fetch(mail+'message/'+message.ID)).json();
      const match = full.HTML.match(/\b[0-9]{6}\b/);
      assert.ok(match, 'Expected the numeric code template');
      return {code:match[0],id:message.ID};
    }
    await new Promise(resolve=>setTimeout(resolve,200));
  }
  throw new Error('No message in local Mailpit');
}

const root=process.env.EXPO_PUBLIC_API_URL+'/api/';
async function call(path, data, device={}, status=200, method=data?'POST':'GET', client='android') {
  const headers={'Content-Type':'application/json','X-Folio-Client':client};
  if(device.accessToken) headers.Authorization='Bearer '+device.accessToken;
  if(device.cookie) headers.Cookie=device.cookie;
  const res=await fetch(root+path,{method,headers,body:data?JSON.stringify(data):undefined});
  assert.equal(res.status,status,path+' returned '+res.status+' (expected '+status+')');
  if(status!==200 && status!==201) return;
  const body=await res.json();
  if(client==='web' && body.accessToken) {
    assert.ok(!body.refreshToken);
    const cookie=res.headers.get('set-cookie');
    assert.ok(cookie.includes('HttpOnly') && cookie.includes('SameSite=Strict'));
    body.cookie=cookie.split(';')[0];
  }
  return body;
}
async function run(){
  await api.signup('Ledger learner',email,password);
  const token=await call('auth/supabase/verify',{email,code:(await readCode()).code});
  await call('profile/onboarding',{currency:'INR',bankName:'Bank',bankBalance:'5000.00',cashBalance:'250.00',
    preferences:{name:'Learner',hideBalances:false,reimbursementMode:'CASH_BASED'}},token);
  const accounts=await call('accounts',null,token);
  const cash=accounts.find(a=>a.type==='CASH').id;

  const {OfflineLedger}=require('../offlineCore');
  const fs=require('node:fs/promises'),os=require('node:os'),path=require('node:path');
  const directory=await fs.mkdtemp(path.join(os.tmpdir(),'dhan-offline-test-'));
  const storage={
    async read(key){try{return JSON.parse(await fs.readFile(path.join(directory,key),'utf8'));}catch(e){if(e.code==='ENOENT')return null;throw e;}},
    async write(key,value){
      const file=path.join(directory,key);
      await fs.writeFile(file+'.new',JSON.stringify(value),{mode:0o600});await fs.rename(file+'.new',file);
    }
  };
  let online=true,loseReply=false;
  const adapter={
    async request(route){if(!online)throw Object.assign(Error('Offline'),{status:0});return call(route,null,token);},
    async dashboard(){if(!online)throw Object.assign(Error('Offline'),{status:0});return call('dashboard',null,token);},
    async record(session,data){
      if(!online)throw Object.assign(Error('Offline'),{status:0});
      await call('transactions',data,token,201);
      if(loseReply){loseReply=false;throw Object.assign(Error('Reply lost'),{status:0});}
    }
  };
  try{
    let ledger=new OfflineLedger(storage,adapter);
    const snapshot=await ledger.connect(token);
    const owner=snapshot.owner;
    online=false;
    const at=new Date().toISOString();
    const data={clientRequestId:crypto.randomUUID(),type:'EXPENSE',sourceAccountId:cash,description:'Offline lunch',amount:'25.50',occurredAt:at};
    await ledger.enqueue(owner,data);
    ledger=new OfflineLedger(storage,adapter);
    assert.equal((await ledger.offline()).state.pending.length,1);
    assert.equal((await call('dashboard',null,token)).total,'5250.00');
    online=true;loseReply=true;
    await assert.rejects(ledger.sync(owner,token),{status:0});
    assert.equal((await call('dashboard',null,token)).total,'5224.50');
    const after=await ledger.sync(owner,token);
    assert.equal(after.pending.length,0);
    assert.equal(after.dashboard.total,'5224.50');
    assert.equal((await call('transactions',null,token)).length,1);
    assert.equal((await call('transactions',null,token))[0].occurredAt,at);
    const bank=accounts.find(a=>a.type==='BANK').id;
    online=false;
    await ledger.enqueue(owner,{clientRequestId:crypto.randomUUID(),type:'INCOME',destinationAccountId:bank,
      description:'Offline income',amount:'100.00',occurredAt:new Date().toISOString()});
    await ledger.enqueue(owner,{clientRequestId:crypto.randomUUID(),type:'TRANSFER',sourceAccountId:bank,destinationAccountId:cash,
      description:'Offline transfer',amount:'20.00',occurredAt:new Date().toISOString()});
    online=true;
    const final=await ledger.sync(owner,token);
    assert.equal(final.dashboard.total,'5324.50');
    assert.equal(final.dashboard.accounts.find(a=>a.id===String(cash)).balance,'244.50');
    assert.equal((await call('transactions',null,token)).length,3);
    await ledger.forget();
    assert.equal(await ledger.offline(),null);
    console.log('Disk restart, offline queue, lost reply and repeated sync produced one expense at the original date. Offline income and transfer also reconciled.');
  }finally{
    await fs.rm(directory,{recursive:true,force:true});
    await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  }
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
