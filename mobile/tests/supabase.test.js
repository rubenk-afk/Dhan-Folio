const {test} = require('node:test');
const assert = require('node:assert/strict');
const api = require('../api');

test('signup passes a trimmed address and keeps the chosen password unchanged', async t=>{
  const fn=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:204}));
  await api.signup(' Test ', ' name@example.invalid ', ' pass word ');
  const [url,req]=fn.mock.calls[0].arguments;
  assert.ok(url.endsWith('/api/auth/supabase/signup'));
  assert.deepEqual(JSON.parse(req.body),{name:'Test',email:'name@example.invalid',password:' pass word '});
  assert.equal(req.headers.Authorization,undefined);
});

test('OTP strings preserve leading zeros and account linking uses the signed-in session', async t=>{
  const fn=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:204}));
  await api.verify('name@example.invalid','012345');
  await api.link('test-token','000123');
  const [verify,link]=fn.mock.calls.map(c=>c.arguments[1]);
  assert.deepEqual(JSON.parse(verify.body),{email:'name@example.invalid',code:'012345'});
  assert.deepEqual(JSON.parse(link.body),{code:'000123'});
  assert.equal(link.headers.Authorization,'Bearer test-token');
});

test('resend, returning email code and password login use separate endpoints', async t=>{
  const fn=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:204}));
  await api.resend('name@example.invalid');
  await api.sendOtp('name@example.invalid');
  await api.signIn('name@example.invalid','test');
  assert.deepEqual(fn.mock.calls.map(c=>new URL(c.arguments[0]).pathname),
    ['/api/auth/supabase/resend','/api/auth/supabase/otp','/api/auth/supabase/login']);
});

test('OTP failure, throttling and provider downtime have actionable feedback', async t=>{
  let status=401;
  t.mock.method(globalThis,'fetch',async()=>({ok:false,status}));
  await assert.rejects(api.verify('name@example.invalid','012345'),/invalid or expired/);
  status=429;
  await assert.rejects(api.resend('name@example.invalid'),/wait/);
  status=503;
  await assert.rejects(api.signIn('name@example.invalid','sample'),/unavailable/);
});

test('authenticator completion sends the opaque challenge and code without an access token',async t=>{
  const fn=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:200,json:async()=>({accessToken:'demo'})}));
  await api.completeMfa('opaque-test-challenge',' 001234 ');
  const [url,req]=fn.mock.calls[0].arguments;
  assert.ok(url.endsWith('/api/auth/mfa'));
  assert.deepEqual(JSON.parse(req.body),{mfaToken:'opaque-test-challenge',code:'001234'});
  assert.equal(req.headers.Authorization,undefined);
});
