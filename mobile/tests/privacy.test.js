const {test}=require('node:test');
const assert=require('node:assert/strict');
const api=require('../api');

test('backup passphrase stays in the authenticated request body',async t=>{
  const fetch=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:200,json:async()=>({format:'dhan-folio-encrypted-backup'})}));
  await api.request('privacy/backup','fictional-token',{passphrase:'fictional long phrase'});
  const [url,request]=fetch.mock.calls[0].arguments;
  assert.ok(url.endsWith('/api/privacy/backup'));
  assert.equal(request.headers.Authorization,'Bearer fictional-token');
  assert.deepEqual(JSON.parse(request.body),{passphrase:'fictional long phrase'});
  assert.equal(url.includes('fictional long phrase'),false);
});

test('backup preview sends a selected envelope and no account selector',async t=>{
  const fetch=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:200,json:async()=>({restoreAvailable:false})}));
  const backup={format:'dhan-folio-encrypted-backup',version:1,ciphertext:'fixture'};
  await api.request('privacy/backup/preview','fictional-token',{passphrase:'fictional long phrase',backup});
  const [,request]=fetch.mock.calls[0].arguments;
  assert.deepEqual(JSON.parse(request.body),{passphrase:'fictional long phrase',backup});
  assert.equal(request.headers.Authorization,'Bearer fictional-token');
});
test('local deletion submits only the reviewed token and exact confirmation',async t=>{
  const fetch=t.mock.method(globalThis,'fetch',async()=>({ok:true,status:204}));
  await api.request('privacy/deletion/confirm','fictional-token',{
    previewToken:'fictional-preview',confirmation:'DELETE MY DHAN FOLIO DATA'});
  const [url,request]=fetch.mock.calls[0].arguments;
  assert.ok(url.endsWith('/api/privacy/deletion/confirm'));
  assert.equal(request.headers.Authorization,'Bearer fictional-token');
  assert.deepEqual(JSON.parse(request.body),{
    previewToken:'fictional-preview',confirmation:'DELETE MY DHAN FOLIO DATA'});
});
