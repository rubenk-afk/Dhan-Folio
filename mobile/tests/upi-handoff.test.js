const {test}=require('node:test');
const assert=require('node:assert/strict');
const {parseRecipient,paymentUrl}=require('../upiHandoff');
test('fixed merchant amount and required reference survive handoff byte for byte',()=>{
  const qr='upi://pay?pa=shop%40bank&pn=Example%20Shop&am=25.50&cu=INR&mc=5411&tr=ORDER%2F123';
  const recipient=parseRecipient(qr);
  assert.equal(recipient.fixedAmount,'25.50');
  assert.equal(recipient.reference,'ORDER/123');
  assert.equal(paymentUrl(recipient,'25.50'),qr);
  assert.throws(()=>paymentUrl(recipient,'9999'));
});
test('dynamic QR retains existing fields and adds only the entered amount',()=>{
  const qr='upi://pay?pa=shop%40bank&pn=Example%20Shop&cu=INR&tr=ORDER%2F123';
  assert.equal(paymentUrl(parseRecipient(qr),'12.50'),qr+'&am=12.50');
});
test('rejects unsupported QR instructions, duplicate fields, unsafe targets and invalid amounts',()=>{
  for(const value of ['https://bank.example/pay','upi://collect?pa=a@bank','upi://pay?pa=shop@bank&pn=Shop&cu=INR&url=https://bad.example',
    'upi://pay?pa=shop@bank&pa=other@bank&pn=Shop&cu=INR','upi://pay?pa=shop@bank&pn=Shop&cu=INR&mc=5411'])
    assert.throws(()=>parseRecipient(value));
  for(const amount of ['0','-1','1.234','1e4',''])assert.throws(()=>paymentUrl(parseRecipient('shop@bank'),amount));
});
