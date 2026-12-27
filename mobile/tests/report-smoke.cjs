// Only for the isolated, locally launched Lesson 7 lab. All destinations are fictional.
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
  const parts=new Intl.DateTimeFormat('en-US',{timeZone:'Asia/Kolkata',year:'numeric',month:'numeric'}).formatToParts(new Date());
  const year=Number(parts.find(p=>p.type==='year').value),month=Number(parts.find(p=>p.type==='month').value);
  const bank=accounts.find(a=>a.type==='BANK').id;
  const path='analytics/report?year='+year+'&month='+month;
  const empty=await call(path,null,token);
  assert.equal(empty.savingsRate,null);
  assert.equal(empty.income,'0.00');
  assert.equal(empty.netSpending,'0.00');
  const post=data=>call('transactions',{description:'Demo',clientRequestId:crypto.randomUUID(),...data},token,201);
  await post({type:'INCOME',amount:'100.00',destinationAccountId:bank});
  const expense=await post({type:'EXPENSE',amount:'25.50',sourceAccountId:cash,merchant:'Canteen',categoryId:category});
  await post({type:'TRANSFER',amount:'50.00',sourceAccountId:bank,destinationAccountId:cash});
  await post({type:'EXPENSE',amount:'10.00',sourceAccountId:cash});
  await call('transactions/'+expense.id+'/refunds',{amount:'5.50',reason:'Adjustment',clientRequestId:crypto.randomUUID()},token,201);
  const report=await call(path,null,token);
  assert.deepEqual([report.income,report.grossSpending,report.refunds,report.netSpending,report.savings,report.savingsRate],
    ['100.00','35.50','5.50','30.00','70.00','70.00']);
  assert.deepEqual(report.categories,[{name:'Meals',amount:'20.00'},{name:'Uncategorized',amount:'10.00'}]);
  assert.deepEqual(report.merchants,[{name:'Canteen',amount:'20.00'},{name:'Unknown merchant',amount:'10.00'}]);
  assert.equal(report.trend.length,6);
  assert.deepEqual(report.trend.at(-1),{year,month,income:'100.00',netSpending:'30.00'});
  const prior=report.trend.at(-2);
  const priorReport=await call('analytics/report?year='+prior.year+'&month='+prior.month,null,token);
  assert.equal(priorReport.netSpending,'0.00');
  assert.equal(priorReport.savingsRate,null);
  assert.equal((await call('dashboard',null,token)).total,'5320.00');
  const exported=require('../reportText').reportText(report,'INR');
  assert.ok(exported.includes('Net savings  70.00') && exported.includes('Canteen  20.00'));
  await call('analytics/report?year='+year+'&month=13',null,token,400);
  await call(path,null,{},401);
  await call('auth/forget',{refreshToken:token.refreshToken},{},204);
  console.log('Monthly cash flow, transfer exclusion, refunds, rankings, trends, empty month, authorization and export text passed.');
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
