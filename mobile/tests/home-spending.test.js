const test=require('node:test');
const assert=require('node:assert/strict');
const {homeSpending,spendingDisplay}=require('../homeSpending');

const report={year:2026,month:12,netSpending:'58.00',
  personalCost:{net:'23.50'},refunds:'2.00',reimbursements:{received:'15.00',paid:'10.00'}};

test('home cash view uses only the server cash-month amount',()=>{
  assert.deepEqual(homeSpending(report,'CASH_BASED',2026,12).value,'58.00');
  assert.match(homeSpending(report,'CASH_BASED',2026,12).explanation,/month cash moved/);
});

test('home personal view uses only the server purchase-month share',()=>{
  assert.equal(homeSpending(report,'PERSONAL_SHARE',2026,12).value,'23.50');
  assert.match(homeSpending(report,'PERSONAL_SHARE',2026,12).explanation,/original purchase month/);
});

test('home never substitutes cash for missing personal data or an older month',()=>{
  assert.equal(homeSpending({...report,personalCost:null},'PERSONAL_SHARE',2026,12),null);
  assert.equal(homeSpending(report,'CASH_BASED',2027,1),null);
  assert.equal(homeSpending(report,'UNKNOWN',2026,12),null);
  assert.equal(homeSpending(report,'PERSONAL_SHARE',2026,12,true),null);
});

test('hidden amounts are absent from visible and accessible Home text',()=>{
  const chosen=homeSpending(report,'PERSONAL_SHARE',2026,12);
  assert.deepEqual(spendingDisplay(chosen,true,'INR'),
    {text:'••••••',label:'Monthly spending amount hidden'});
  assert.deepEqual(spendingDisplay(chosen,false,'INR'),
    {text:'₹23.50',label:'Your share of purchases INR 23.50'});
});
