// Only for the isolated, locally launched Lesson 3 lab. All destinations are fictional.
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

async function run() {
  const unverified = await fetch(process.env.EXPO_PUBLIC_API_URL+'/api/users',{
    method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:'Test',email,password})});
  assert.ok(!unverified.ok, 'Run only with the Lesson 3 launcher');
  await api.signup('Test Learner',email,password);
  await assert.rejects(api.signIn(email,password),{status:401});
  let first = await readCode();
  if (process.argv.includes('--resend')) {
    console.log('Waiting for the local 30-second resend interval…');
    await new Promise(resolve=>setTimeout(resolve,31000));
    await api.resend(email);
    const newer=await readCode(first.id);
    if (newer.code!==first.code) await assert.rejects(api.verify(email,first.code),{status:401});
    first=newer;
    console.log('Replacement email received.');
  }
  const wrong = first.code === '000000' ? '111111' : '000000';
  await assert.rejects(api.verify(email,wrong),{status:401});
  const result = await api.verify(email,first.code);
  assert.deepEqual(Object.keys(result).sort(), ['accessToken','tokenType']);
  await assert.rejects(api.verify(email,first.code),{status:401});
  const token = result.accessToken;
  assert.equal((await api.dashboard(token)).accounts.length,0);
  await api.createAccount(token,{name:'Study',type:'CASH',initialBalance:'250.25'});
  await api.logout(token);
  await assert.rejects(api.dashboard(token),{status:401});
  await assert.rejects(api.signIn(email,crypto.randomUUID()),{status:401});
  const again = await api.signIn(email,password);
  assert.equal((await api.dashboard(again.accessToken)).total,'250.25');
  await api.logout(again.accessToken);
  await api.sendOtp(email);
  const second = await readCode(first.id);
  const byCode = await api.verify(email,second.code);
  assert.equal((await api.dashboard(byCode.accessToken)).total,'250.25');
  await api.logout(byCode.accessToken);
  console.log('Passed: signup, unconfirmed login, wrong and reused OTP, verified session, ledger, logout, password and email-code return.');
}
run().catch(e=>{console.error(e.message,e.status||'',e.stack?.split('\n').slice(-3).join('\n'));process.exitCode=1;});
