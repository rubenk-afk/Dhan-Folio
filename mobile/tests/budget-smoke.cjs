// Only for the isolated, locally launched Lesson 6 lab. All destinations are fictional.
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
  const category=(await call('categories',{name:'Meals',type:'EXPENSE'},token,201)).id;
  const salary=(await call('categories',{name:'Salary',type:'INCOME'},token,201)).id;
  const parts=new Intl.DateTimeFormat('en-US',{timeZone:'Asia/Kolkata',year:'numeric',month:'numeric'}).formatToParts(new Date());
  const year=Number(parts.find(p=>p.type==='year').value),month=Number(parts.find(p=>p.type==='month').value);
  const plan={categoryId:category,limitAmount:'100.00',year,month};
  const budget=(await call('budgets',plan,token,201)).id;
  await call('budgets',plan,token,409);
  await call('budgets',{...plan,categoryId:salary},token,400);
  const list=()=>call('budgets?year='+year+'&month='+month,null,token);
  const expense=(await call('transactions',{type:'EXPENSE',sourceAccountId:cash,amount:'25.50',
    description:'Lunch',categoryId:category,clientRequestId:crypto.randomUUID()},token,201)).id;
  assert.equal((await list())[0].exactRemaining,'74.50');
  await call('transactions/'+expense+'/category',{expectedRevision:0},token,204,'DELETE');
  assert.equal((await list())[0].exactSpent,'0.00');
  await call('transactions/'+expense+'/category',{categoryId:category,expectedRevision:1},token,204,'PATCH');
  await call('budgets/'+budget,{limitAmount:'20.00'},token,204,'PATCH');
  await call('categories/'+category,{name:'Campus meals'},token,204,'PATCH');
  const result=(await list())[0];
  assert.equal(result.exactRemaining,'-5.50');
  assert.equal(result.categoryName,'Campus meals');
  assert.equal(result.percentageUsed,127.5);
  const priorMonth=month===1?12:month-1;
  const priorYear=month===1?year-1:year;
  await call('budgets',{...plan,year:priorYear,month:priorMonth},token,201);
  const prior=await call('budgets?year='+priorYear+'&month='+priorMonth,null,token);
  assert.equal(prior[0].exactSpent,'0.00');
  await call('transactions/'+expense+'/refunds',{amount:'5.50',reason:'Partial refund',clientRequestId:crypto.randomUUID()},token,201);
  const adjusted=(await list())[0];
  assert.equal(adjusted.exactGross,'25.50');
  assert.equal(adjusted.exactRefunded,'5.50');
  assert.equal(adjusted.exactSpent,'20.00');
  assert.equal(adjusted.exactRemaining,'0.00');
  await call('categories/'+category,null,token,204,'DELETE');
  assert.ok(!(await call('categories',null,token)).some(c=>c.id===category));
  assert.equal((await list())[0].exactSpent,'20.00');
  assert.equal((await call('dashboard',null,token)).total,'5230.00');
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Categorized posting, monthly limits, duplicate rejection, reassignment, overspending, monthly isolation, partial refunds and archive history passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
