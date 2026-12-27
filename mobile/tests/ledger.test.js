const test = require('node:test');
const assert = require('node:assert/strict');
const {parseAmount, summarize, merge} = require('../ledger');
test('exact input with up to two decimal places', () => {
  assert.equal(parseAmount('825.50'), 82550);
  assert.equal(parseAmount('0.1'), 10);
  for (const text of ['0', '', '0.00', '-3', '0.001', '1e6', '1,00', 'NaN']) {
    assert.equal(parseAmount(text), null);
  }
});
test('a transfer neither creates money nor consumes a budget', () => {
  const entries = [['INCOME',250000],['EXPENSE',82550],['TRANSFER',50000]]
    .map(([kind,amount])=>({kind,amount,currency:'INR'}));
  assert.deepEqual(summarize(entries,'INR'),{bank:617450,cash:50000,income:250000,spent:82550});
  assert.equal(summarize(entries,'USD').bank,0);
});
test('a late reply cannot overwrite a newer offline edit', () => {
  const first = {id:'one',edited:1,revision:'a'};
  const next = {...first,edited:2,revision:'b'};
  const last = {...next,revision:'c',removed:true};
  assert.deepEqual(merge([next,last],[first, next]),[last]);
  assert.deepEqual(merge([first, next],[last,next]),[last]);
});
