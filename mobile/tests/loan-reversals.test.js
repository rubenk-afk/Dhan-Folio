const test=require('node:test');
const assert=require('node:assert/strict');
const {reversibleLoanEvents}=require('../loanReversals');

test('older repayment and interest remain reviewable after later entries',()=>{
  const rows=[{id:1,kind:'OPEN'},{id:2,kind:'REPAY'},{id:3,kind:'REPAY'},
    {id:4,kind:'INTEREST'},{id:5,kind:'REVERSAL',reversesEventId:3}];
  assert.deepEqual(reversibleLoanEvents(rows).map(event=>event.id),[2,4]);
});

test('a reversed loan entry is never offered again',()=>{
  const rows=[{id:1,kind:'OPEN'},{id:2,kind:'INTEREST'},
    {id:3,kind:'REVERSAL',reversesEventId:2}];
  assert.deepEqual(reversibleLoanEvents(rows),[]);
});
