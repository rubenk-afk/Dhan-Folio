const {test}=require('node:test');
const assert=require('node:assert/strict');
const {parseRecipient,paymentUrl}=require('../upiHandoff');
test('only a UPI payee and checked INR amount enter the external intent',()=>{
  const recipient=parseRecipient('upi://pay?pa=shop%40bank&pn=Example%20Shop&am=9999&tr=untrusted');
  assert.deepEqual(recipient,{address:'shop@bank',name:'Example Shop'});
  const url=paymentUrl(recipient,'25.50');
  assert.equal(url,'upi://pay?pa=shop%40bank&pn=Example+Shop&am=25.50&cu=INR');
  assert.ok(!url.includes('9999')&&!url.includes('untrusted'));
});
test('rejects non-UPI targets and invalid money before any external handoff',()=>{
  for(const value of ['https://bank.example/pay','upi://collect?pa=a@bank','upi://pay?pa=','upi://pay?pa=bad..id@bank'])
    assert.throws(()=>parseRecipient(value));
  for(const amount of ['0','-1','1.234','1e4',''])assert.throws(()=>paymentUrl({address:'a@bank'},amount));
});
