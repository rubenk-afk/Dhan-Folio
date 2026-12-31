const test=require('node:test');
const assert=require('node:assert/strict');
const {cashCandidates}=require('../reimbursementCash');

const accounts=[{id:1,currency:'INR'},{id:2,currency:'USD'}];
const payment={fromParticipantKey:'FRIEND:7',toParticipantKey:'OWNER',exactAmount:'40.00'};
const entry=(id,amount,extra={})=>({id,type:'INCOME',exactAmount:amount,destinationAccountId:1,
  paymentSource:'MANUAL',categoryId:null,...extra});

test('partial matches use only owned ledger-currency cash entries at or below the due amount',()=>{
  const rows=[entry(1,'15.00'),entry(2,'25.00'),entry(3,'40.00'),entry(4,'40.01'),
    entry(5,'10.00',{destinationAccountId:2}),entry(6,'10.00',{categoryId:3}),
    entry(7,'10.00',{nativeAmount:'10.00'}),entry(8,'10.00',{type:'EXPENSE'})];
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',true).map(x=>x.id),[1,2,3]);
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',false).map(x=>x.id),[3]);
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',true,[1,3]).map(x=>x.id),[2]);
});

test('owner-paid reimbursements require expense entries',()=>{
  const due={fromParticipantKey:'OWNER',toParticipantKey:'FRIEND:7',exactAmount:'25.00'};
  assert.deepEqual(cashCandidates([entry(1,'10.00'),entry(2,'10.00',
    {type:'EXPENSE',sourceAccountId:1})],accounts,due,'INR',true).map(x=>x.id),[2]);
});

test('only confirmed linked UPI reviews offer exact matches; partial allocation remains manual',()=>{
  const rows=[entry(1,'40.00',{paymentSource:'UPI'}),entry(2,'40.00',{paymentSource:'UPI'}),
    entry(3,'20.00',{paymentSource:'UPI'}),entry(4,'40.00',{paymentSource:'UPI',categoryId:2})];
  const captures=[{linkedTransactionId:1,status:'CONFIRMED',direction:'CREDIT',exactAmount:'40.00'},
    {linkedTransactionId:2,status:'PENDING_REVIEW',direction:'CREDIT',exactAmount:'40.00'},
    {linkedTransactionId:3,status:'CONFIRMED',direction:'CREDIT',exactAmount:'20.00'},
    {linkedTransactionId:4,status:'CONFIRMED',direction:'CREDIT',exactAmount:'40.00'}];
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',false,[],captures).map(x=>x.id),[1]);
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',true,[],captures).map(x=>x.id),[]);
  assert.deepEqual(cashCandidates(rows,accounts,payment,'INR',false,[1],captures).map(x=>x.id),[]);
});
