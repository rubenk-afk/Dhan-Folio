// Only for the isolated, locally launched Lesson 9 lab. All destinations are fictional.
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
  const event={clientEventId:crypto.randomUUID(),direction:'DEBIT',amount:'25.50',
    sourcePackage:'android.sms',referenceId:'TEST'+Date.now(),occurredAt:new Date().toISOString()};
  const capture=await call('upi/captures',event,token,201);
  const repeat=await call('upi/captures',event,token,200);
  assert.equal(capture.id,repeat.id);
  const duplicate=await call('upi/captures',{...event,clientEventId:crypto.randomUUID(),sourcePackage:'com.google.android.apps.nbu.paisa.user'},token,201);
  assert.equal(duplicate.status,'POSSIBLE_DUPLICATE');
  assert.equal((await call('dashboard',null,token)).total,'5250.00');
  await call('upi/review',{captureId:duplicate.id,action:'DISMISS'},token);
  await call('upi/review',{captureId:capture.id,action:'CONFIRM',accountId:cash,allowPotentialDuplicate:true},token);
  assert.equal((await call('dashboard',null,token)).total,'5224.50');
  await call('upi/review',{captureId:capture.id,action:'CONFIRM',accountId:cash},token,409);
  const third=await call('upi/captures',{...event,clientEventId:crypto.randomUUID()},token,201);
  await call('upi/review',{captureId:third.id,action:'CONFIRM',accountId:cash,allowPotentialDuplicate:true},token,409);
  await call('upi/review',{captureId:third.id,action:'DISMISS'},token);
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Capture replay, cross-source duplicate detection, review, dismissal and single debit passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
