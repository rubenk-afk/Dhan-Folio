// Only for the isolated, locally launched Lesson 4 lab. All destinations are fictional.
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
async function run() {
  await call('auth/refresh',{}, {},401);
  await api.signup('First learner',email,password);
  const first=await readCode();
  const android=await call('auth/supabase/verify',{email,code:first.code});
  assert.ok(android.refreshToken);
  assert.equal((await call('profile',null,android)).onboarded,false);
  await call('dashboard',null,android,403);
  const preferences={name:'Learner',reimbursementMode:'PERSONAL_SHARE',hideBalances:true};
  const setup={preferences,currency:'USD',bankName:'Study',bankBalance:'1600.01',cashBalance:'12.00'};
  await call('profile/onboarding',{...setup,cashBalance:'-1'},android,400);
  await Promise.all([1,2].map(()=>call('profile/onboarding',setup,android)));
  await call('profile/onboarding',{...setup,currency:'EUR'},android);
  const dash=await call('dashboard',null,android);
  assert.equal(dash.accounts.length,2);
  assert.equal(dash.recent.length,0);
  assert.equal(dash.total,'1612.01');
  const saved=await call('profile/preferences',{...preferences,name:'Edited'},android,200,'PATCH');
  assert.equal(saved.currency,'USD');
  assert.equal(saved.name,'Edited');
  const renewed=await call('auth/refresh',{refreshToken:android.refreshToken});
  assert.ok(renewed.refreshToken!==android.refreshToken);
  assert.equal(renewed.sessionId,android.sessionId);
  assert.equal((await call('profile',null,renewed)).name,'Edited');
  console.log('Setup, validation, duplicate requests, exact totals and profile edits passed.');
  const login=await api.signIn(email,password);
  assert.equal(login.requiresCode,'true');
  assert.ok(!login.accessToken);
  const second=await readCode(first.id);
  const web=await call('auth/supabase/verify',{email,code:second.code},{},200,'POST','web');
  const again=await call('auth/refresh',{}, {cookie:web.cookie},200,'POST','web');
  assert.ok(again.cookie!==web.cookie);
  assert.equal((await call('profile/sessions',null,again)).length,2);
  await call('auth/refresh',{refreshToken:android.refreshToken},{},401);
  await call('dashboard',null,renewed,401);
  assert.equal((await call('profile/sessions',null,again)).length,1);
  console.log('Password challenge, web cookies, rotation, reuse detection and device isolation passed.');
  await new Promise(resolve=>setTimeout(resolve,31000));
  await call('auth/supabase/recover',{email},{},204);
  const third=await readCode(second.id);
  const replacement=crypto.randomUUID();
  await call('auth/supabase/reset',{email,code:third.code,password:replacement},{},204);
  await call('dashboard',null,again,401);
  await call('auth/refresh',{}, {cookie:again.cookie},401,'POST','web');
  await assert.rejects(api.signIn(email,password),{status:401});
  console.log('Password reset invalidated outstanding sessions and the old password.');
  await new Promise(resolve=>setTimeout(resolve,31000));
  await api.signIn(email,replacement);
  const fourth=await readCode(third.id);
  const last=await call('auth/supabase/verify',{email,code:fourth.code});
  assert.equal((await call('dashboard',null,last)).total,'1612.01');
  await call('auth/forget',{refreshToken:last.refreshToken},{},204);
  await call('dashboard',null,last,401);
  await call('auth/refresh',{refreshToken:last.refreshToken},{},401);
  console.log('New password, returning ledger and sign-out passed.');
}
run().catch(e=>{console.error(e.message,e.status||'',e.stack?.split('\n').slice(-3).join('\n'));process.exitCode=1;});
