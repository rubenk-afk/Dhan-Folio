const test=require('node:test');
const assert=require('node:assert/strict');
const {reversibleLoanEvents,cancellableOpening}=require('../loanReversals');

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

test('opening cancellation is offered only before any later loan event',()=>{
  const opening={id:1,kind:'OPEN'};
  assert.deepEqual(cancellableOpening([opening]),opening);
  assert.equal(cancellableOpening([opening,{id:2,kind:'REPAY'}]),null);
  assert.equal(cancellableOpening([opening,{id:2,kind:'INTEREST'}]),null);
  assert.equal(cancellableOpening([opening,{id:2,kind:'REVERSAL',reversesEventId:1}]),null);
});
