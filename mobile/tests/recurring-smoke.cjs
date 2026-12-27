// Only for the isolated, locally launched Lesson 11 lab. All destinations are fictional.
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

  const parts=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());
  const part=name=>parts.find(p=>p.type===name).value;
  const date=part('year')+'-'+part('month')+'-'+part('day');
  const template={clientRequestId:crypto.randomUUID(),title:'Monthly lunch',type:'EXPENSE',amount:'25.50',
    sourceAccountId:cash,destinationAccountId:null,categoryId:null,firstDate:date,frequency:'MONTHLY',reminderDays:1,autoPost:false};
  const plan=await call('recurring',template,token);
  const same=await call('recurring',template,token);
  assert.equal(same.id,plan.id);
  assert.equal(plan.due,true);
  assert.equal(plan.reminderDue,true);
  assert.equal((await call('dashboard',null,token)).total,'5250.00');
  await call('recurring',{...template,title:'changed'},token,409);
  const path='recurring/'+plan.id;
  const action={date,action:'RECORD'};
  const [one,two]=await Promise.all([call(path+'/occurrences',action,token),call(path+'/occurrences',action,token)]);
  assert.equal(one.transactionId,two.transactionId);
  assert.equal((await call('dashboard',null,token)).total,'5224.50');
  assert.equal((await call(path+'/history',null,token)).length,1);
  await call(path+'/occurrences',{date,action:'SKIP'},token,409);
  const next=(await call('recurring',null,token)).find(p=>p.id===plan.id);
  assert.ok(next.nextDate>date);
  await call(path+'/occurrences',{date:next.nextDate,action:'RECORD'},token,409);
  await call(path,{paused:true},token,200,'PATCH');
  assert.equal((await call('recurring',null,token))[0].paused,true);
  const skip=await call('recurring',{...template,clientRequestId:crypto.randomUUID(),frequency:'WEEKLY',title:'Skipped bill'},token);
  await call('recurring/'+skip.id+'/occurrences',{date,action:'SKIP'},token);
  assert.equal((await call('dashboard',null,token)).total,'5224.50');
  const automatic=await call('recurring',{...template,clientRequestId:crypto.randomUUID(),title:'Automatic bill',amount:'1.00',autoPost:true},token);
  let recorded=false;
  for(let i=0;i<40;i++){
    const history=await call('recurring/'+automatic.id+'/history',null,token);
    if(history.length){recorded=true;break;}
    await new Promise(resolve=>setTimeout(resolve,1000));
  }
  assert.ok(recorded,'Scheduled worker should record the due automatic plan');
  assert.equal((await call('dashboard',null,token)).total,'5223.50');
  const rejected=await call('recurring',{...template,clientRequestId:crypto.randomUUID(),amount:'999.00',title:'Insufficient balance'},token);
  await call('recurring/'+rejected.id+'/occurrences',{date,action:'RECORD'},token,409);
  assert.equal((await call('recurring/'+rejected.id+'/history',null,token)).length,0);
  assert.equal((await call('dashboard',null,token)).total,'5223.50');
  await call('recurring',null,{},401);
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Schedule retry, concurrent posting, due reminders, future rejection, pause, skip, automatic worker and insufficient-funds rollback passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
