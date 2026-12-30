const test=require('node:test');
const assert=require('node:assert/strict');
const {remaining,reviewedAmount,refunded,foreignQuote}=require('../refundReview');

test('reviewed partial refunds retain exact cents and block over-refunding',()=>{
  const history=[{amount:'1.37'},{amount:'0.52'}];
  assert.equal(remaining('10.00',history),'8.11');
  assert.equal(refunded(history),'1.89');
  assert.equal(reviewedAmount('8.11','10.00',history),'8.11');
  assert.throws(()=>reviewedAmount('8.12','10.00',history),/exceeds/);
  assert.throws(()=>reviewedAmount('0','10.00',history),/positive/);
  assert.throws(()=>reviewedAmount('1.001','10.00',history),/positive/);
});
test('foreign partial refunds allocate original reporting value and final rounding exactly',()=>{
  const first=foreignQuote('1.00','1.00','3.00',[]);
  assert.deepEqual(first,{nativeAmount:'1.00',amount:'0.33',remainingNative:'2.00',remainingLedger:'0.67'});
  const history=[{exactNativeAmount:'1.00',exactAmount:'0.33'}];
  const second=foreignQuote('1.00','1.00','3.00',history);
  assert.equal(second.amount,'0.34');
  history.push({exactNativeAmount:'1.00',exactAmount:'0.34'});
  const last=foreignQuote('1.00','1.00','3.00',history);
  assert.equal(last.amount,'0.33');assert.equal(last.remainingLedger,'0.00');
  assert.throws(()=>foreignQuote('1.01','1.00','3.00',history),/remaining native/);
  assert.throws(()=>foreignQuote('0.01','1.00','3.00',[]),/too small/);
});

test('large amounts are compared as integer cents',()=>{
  assert.equal(remaining('99999999999999999.99',[{amount:0.01,exactAmount:'0.01'}]),'99999999999999999.98');
  assert.equal(refunded([{amount:10000000000000000,exactAmount:'9999999999999999.99'}]),'9999999999999999.99');
});
