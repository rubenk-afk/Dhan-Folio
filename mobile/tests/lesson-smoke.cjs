// Run only with lesson.py. This creates a fresh fictional user on the local fixture server.
process.env.EXPO_PUBLIC_API_URL = 'http://127.0.0.1:8092';
const assert = require('node:assert/strict');
const api = require('../api');
const {transaction} = require('../money');

async function main() {
  const email = crypto.randomUUID() + '@example.invalid';
  const password = crypto.randomUUID();
  const registration = await fetch(process.env.EXPO_PUBLIC_API_URL + '/api/users', {
    method:'POST', headers:{'Content-Type':'application/json'},
    body:JSON.stringify({name:'Retry test',email,password})
  });
  assert.equal(registration.status, 201);
  const {accessToken} = await api.login(email, password);
  try {
    await api.createAccount(accessToken, {type:'BANK', name:'Sample', initialBalance:'100.00'});
    const {accounts} = await api.dashboard(accessToken);
    const entry = transaction({type:'EXPENSE', name:'Tea', value:'74.50', from:accounts[0].id},
      accounts, crypto.randomUUID());

    // Drop the response only after the real server commits the first request.
    const original = global.fetch;
    let savedId;
    try {
      global.fetch = async (...args) => {
        const response = await original(...args);
        if (response.status === 201) savedId = (await response.json()).id;
        throw new TypeError('Simulated lost response');
      };
      await assert.rejects(api.record(accessToken, entry), {status:0});
    } finally { global.fetch = original; }

    assert.ok(savedId);
    const retry = await api.record(accessToken, entry);
    assert.equal(retry.id, savedId);
    const home = await api.dashboard(accessToken);
    assert.equal(home.total, '25.50');
    assert.equal(home.recent.length, 1);
    await assert.rejects(api.record(accessToken,{...entry,amount:'10.00'}), {status:409});
  } finally { await api.logout(accessToken); }
  await assert.rejects(api.dashboard(accessToken), {status:401});
  console.log('Passed: lost response, same-ID retry, one debit, conflict and revoked session.');
}
main().catch(e=>{console.error(e); process.exitCode=1;});
