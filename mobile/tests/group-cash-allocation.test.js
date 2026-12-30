const {test}=require('node:test');
const assert=require('node:assert/strict');
const {allocationCandidates,cents}=require('../groupCashAllocation');

test('one cash entry shows the remaining amount after two allocations',()=>{
  const entries=[{id:1,type:'INCOME',exactAmount:'30.00',paymentSource:'MANUAL',destinationAccountId:4,revision:0},
    {id:2,type:'EXPENSE',exactAmount:'20.00',paymentSource:'MANUAL',sourceAccountId:5},
    {id:3,type:'INCOME',exactAmount:'30.00',paymentSource:'UPI',destinationAccountId:4}];
  const accounts=[{id:4,currency:'INR'},{id:5,currency:'USD'}];
  const choices=allocationCandidates(entries,accounts,{1:'25.00'},'INR');
  assert.equal(choices.length,1);
  assert.equal(choices[0].allocated,'25.00');
  assert.equal(choices[0].remaining,'5.00');
  assert.equal(cents(choices[0].remaining),500n);
});
