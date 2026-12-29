const test=require('node:test');
const assert=require('node:assert/strict');
const {remaining,reviewedAmount,refunded}=require('../refundReview');

test('reviewed partial refunds retain exact cents and block over-refunding',()=>{
  const history=[{amount:'1.37'},{amount:'0.52'}];
  assert.equal(remaining('10.00',history),'8.11');
  assert.equal(refunded(history),'1.89');
  assert.equal(reviewedAmount('8.11','10.00',history),'8.11');
  assert.throws(()=>reviewedAmount('8.12','10.00',history),/exceeds/);
  assert.throws(()=>reviewedAmount('0','10.00',history),/positive/);
  assert.throws(()=>reviewedAmount('1.001','10.00',history),/positive/);
});

test('large amounts are compared as integer cents',()=>{
  assert.equal(remaining('99999999999999999.99',[{amount:0.01,exactAmount:'0.01'}]),'99999999999999999.98');
  assert.equal(refunded([{amount:10000000000000000,exactAmount:'9999999999999999.99'}]),'9999999999999999.99');
});
