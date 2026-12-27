const test = require('node:test');
const assert = require('node:assert/strict');
const {decimal, rupees, transaction} = require('../money');
const api = require('../api');
const accounts = [{id:'1', balance:'100.00'}, {id:'2', balance:'0.00'}];
const form = {type:'TRANSFER', from:'1', to:'2', name:' Cash ', value:'74.5'};

test('INR round trip never relies on floating point', () => {
  assert.equal(decimal('00074.5'),'74.50');
  assert.equal(decimal('0',true),'0.00');
  assert.equal(rupees('1000000.99'),'₹10,00,000.99');
  assert.equal(rupees(decimal('99999999999999999.99')),'₹99,99,99,99,99,99,99,999.99');
  for (const bad of ['0', '1e5','7.999','-1','', '100000000000000000']) assert.equal(decimal(bad),null);
});

test('each entry sends exactly the required account sides', () => {
  const transfer = transaction(form, accounts, 'same');
  assert.deepEqual(transfer, {type:'TRANSFER', amount:'74.50', description:'Cash',
    clientRequestId:'same', sourceAccountId:'1', destinationAccountId:'2'});
  assert.equal(transaction({...form,type:'INCOME'},accounts,'x').sourceAccountId, undefined);
  assert.equal(transaction({...form,type:'EXPENSE'},accounts,'x').destinationAccountId, undefined);
  assert.throws(()=>transaction({...form,to:'1'},accounts,'x'),/different/);
  assert.throws(()=>transaction({...form,value:'100.01'},accounts,'x'),/insufficient/);
  assert.throws(()=>transaction({...form,value:'1000'},accounts,'x'),/insufficient/);
});

test('login is public, subsequent requests carry the token and retries preserve the key', async t => {
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({url,...options});
    return {ok:true, status:200, json:async()=>({accessToken:'sample'})};
  });
  const {accessToken} = await api.login(' a@example.invalid ','sample');
  await api.dashboard(accessToken);
  const payload = transaction(form, accounts, 'same');
  await api.record(accessToken, payload);
  await api.record(accessToken, payload);
  assert.equal(calls[0].headers.Authorization, undefined);
  assert.equal(calls[1].headers.Authorization,'Bearer sample');
  assert.equal(calls[1].method,'GET');
  assert.equal(calls[2].body,calls[3].body);
});

test('an expired session raises a sign-in error', async t => {
  t.mock.method(globalThis,'fetch',async()=>({ok:false,status:401}));
  await assert.rejects(api.dashboard('expired'), {status:401});
});
