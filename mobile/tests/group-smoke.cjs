// Only for the isolated, locally launched Lesson 8 lab. All destinations are fictional.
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
  const g=await call('groups',{name:'Study trip'},token,201);
  const path='groups/'+g.id;
  const friend=async name=>{
    const f=await call('friends',{name},token,201);
    await call(path+'/members',{friendId:f.id},token,201);
    return f.id;
  };
  const asha=await friend('Asha'),dev=await friend('Dev');
  const tx=await call('transactions',{type:'EXPENSE',description:'Lunch',amount:'100.00',sourceAccountId:cash,
    clientRequestId:crypto.randomUUID()},token,201);
  const ids=[null,asha,dev];
  const bill={title:'Lunch',amount:'100.00',sourceTransactionId:tx.id,splitMode:'EQUAL',participants:ids.map(friendId=>({friendId}))};
  const saved=await call(path+'/expenses',bill,token,201);
  assert.deepEqual(saved.splits.map(p=>p.exactAmount).sort(),['33.33','33.33','33.34']);
  const balance=()=>call(path+'/balances',null,token);
  const net=async id=>(await balance()).balances.find(b=>b.friendId===id).exactNet;
  assert.equal(await net(null),'66.66');
  assert.equal((await balance()).suggestedPayments.length,2);
  const pay={fromFriendId:asha,toFriendId:null,amount:'20.00',clientRequestId:crypto.randomUUID()};
  const first=await call(path+'/settlements',pay,token,201);
  const again=await call(path+'/settlements',pay,token,201);
  assert.equal(first.id,again.id);
  assert.equal(await net(asha),'-13.33');
  await call(path+'/settlements',{...pay,amount:'14.00',clientRequestId:crypto.randomUUID()},token,409);
  const finishA=await call(path+'/settlements',{...pay,amount:'13.33',clientRequestId:crypto.randomUUID()},token,201);
  const finishD=await call(path+'/settlements',{...pay,fromFriendId:dev,amount:'33.33',clientRequestId:crypto.randomUUID()},token,201);
  assert.equal((await balance()).suggestedPayments.length,0);
  assert.equal(await net(null),'0.00');
  await call(path+'/expenses/'+saved.id,null,token,409,'DELETE');
  await call(path+'/settlements/'+finishD.id,null,token,204,'DELETE');
  await call(path+'/settlements/'+finishA.id,null,token,204,'DELETE');
  await call(path+'/settlements/'+first.id,null,token,204,'DELETE');
  assert.equal(await net(asha),'-33.33');
  await call(path+'/expenses/'+saved.id,null,token,204,'DELETE');
  assert.equal((await balance()).suggestedPayments.length,0);
  for(const [mode,values] of [['EXACT',['10.00','20.00','70.00']],['PERCENTAGE',['10','20','70']],['CUSTOM',['1','2','7']]]){
    const data={title:mode,amount:'100.00',paidByFriendId:asha,splitMode:mode,
      participants:ids.map((friendId,i)=>({friendId,[mode==='EXACT'?'amount':'portion']:values[i]}))};
    const row=await call(path+'/expenses',data,token,201);
    assert.deepEqual(row.splits.map(p=>p.exactAmount).sort(),['10.00','20.00','70.00']);
    await call(path+'/expenses/'+row.id,null,token,204,'DELETE');
  }
  assert.equal((await call('dashboard',null,token)).total,'5150.00');
  await call(path+'/balances',null,{},401);
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Four split modes, payer selection, exact rounding, linked purchase, partial repayment, repeat submission, limits and reversals passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
