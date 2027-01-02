const test=require('node:test');
const assert=require('node:assert/strict');
const {ledgerFromNative,reviewForeignCorrection}=require('../foreignCorrection');
const txn={nativeAmount:'3.00',nativeCurrency:'USD',paymentSource:'MANUAL',type:'EXPENSE',
  occurredAt:'2026-12-29T06:30:00Z'};
const accounts=[{id:1,currency:'USD',type:'BANK'},{id:2,currency:'INR',type:'BANK'}];
test('native cents and explicit dated rate yield exact reporting cents',()=>{
  assert.deepEqual(ledgerFromNative('3.00','0.333333333333'),{nativeAmount:'3.00',amount:'1.00'});
  assert.deepEqual(reviewForeignCorrection(txn,accounts,'INR',{accountId:1,nativeAmount:'3.00',amount:'1.00',
    ledgerPerNative:'0.333333333333',conversionDate:'2026-12-29'}),{
      accountId:1,nativeAmount:'3.00',amount:'1.00',ledgerPerNative:'0.333333333333',conversionDate:'2026-12-29'});
});
test('review rejects guessed rates, mismatched reporting amounts, dates and account currencies',()=>{
  const valid={accountId:1,nativeAmount:'3.00',amount:'1.00',ledgerPerNative:'0.333333333333',conversionDate:'2026-12-29'};
  for(const changed of [{amount:'0.99'},{ledgerPerNative:'0'},{ledgerPerNative:'0.3333333333333'},
    {conversionDate:'2026-12-30'},{conversionDate:'2026-02-30'},{accountId:2}])
    assert.throws(()=>reviewForeignCorrection(txn,accounts,'INR',{...valid,...changed}));
});
test('review accepts the dashboard string account ID for the same numeric form selection',()=>{
  const quote=reviewForeignCorrection(txn,[{id:'1',currency:'USD',type:'BANK'}],'INR',
    {accountId:1,nativeAmount:'3.00',amount:'1.00',ledgerPerNative:'0.333333333333',
      conversionDate:'2026-12-29'});
  assert.equal(String(quote.accountId),'1');
});
