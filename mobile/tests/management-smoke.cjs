// Only for the isolated, locally launched Lesson 5 lab. All destinations are fictional.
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
  if(status!==200) return;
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
  const bank=accounts.find(a=>a.type==='BANK').id;
  const cash=accounts.find(a=>a.type==='CASH').id;
  await call('accounts',{type:'WALLET',name:'Wallet',initialBalance:'0.00'},token,201);
  const id=(await call('accounts',null,token)).find(a=>a.name==='Wallet').id;
  await call('accounts/'+id,{name:'Campus wallet',provider:'Campus'},token,204,'PATCH');
  await call('accounts/'+id,null,token,204,'DELETE');
  assert.ok((await call('accounts/archived',null,token)).some(a=>a.id===id));
  await call('accounts/'+id+'/restore',{},token,204);
  await call('accounts/'+bank,null,token,409,'DELETE');
  for(const [type,amount,sourceAccountId,destinationAccountId] of [
    ['INCOME','100.00',null,bank],['EXPENSE','25.50',cash,null],['TRANSFER','200.00',bank,cash]
  ]){
    const data={type,amount,sourceAccountId,destinationAccountId,description:type,clientRequestId:crypto.randomUUID()};
    await call('transactions',data,token,201);
    await call('transactions',data,token,201);
  }
  const history=await call('transactions',null,token);
  assert.equal(history.length,3);
  const expense=history.find(t=>t.type==='EXPENSE');
  assert.equal(expense.exactAmount,'25.50');
  await call('transactions/'+expense.id,{description:'Lunch',merchant:'Canteen',note:'Tuesday'},token,204,'PATCH');
  assert.equal((await call('transactions/'+expense.id,null,token)).note,'Tuesday');
  const dashboard=await call('dashboard',null,token);
  assert.equal(dashboard.total,'5324.50');
  assert.equal(dashboard.accounts.find(a=>a.type==='CASH').balance,'424.50');
  assert.equal(dashboard.accounts.find(a=>a.type==='BANK').balance,'4900.00');
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Account lifecycle, three posting types, retries, history edits and exact balances passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
