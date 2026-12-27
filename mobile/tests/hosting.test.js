const {test}=require('node:test');
const assert=require('node:assert/strict');
const {publicApi}=require('../scripts/hosting-config.cjs');
test('hosting requires an explicit HTTPS API origin and normalizes its trailing slash',()=>{
  assert.equal(publicApi('https://api.example.invalid/'),'https://api.example.invalid');
  for(const value of [undefined,'http://127.0.0.1:8092','https://user:secret@api.example.invalid',
    'https://api.example.invalid/api','https://api.example.invalid/?secret=key','https://localhost/'])
    assert.throws(()=>publicApi(value));
});
