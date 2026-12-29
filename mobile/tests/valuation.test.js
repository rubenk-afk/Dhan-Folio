const {test}=require('node:test');
const assert=require('node:assert/strict');
const {kolkataToday}=require('../valuationDate');

test('manual rate form defaults to the Asia Kolkata calendar date at UTC midnight',()=>{
  assert.equal(kolkataToday(new Date('2026-12-29T20:00:00Z')),'2026-12-30');
  assert.equal(kolkataToday(new Date('2026-12-30T17:59:00Z')),'2026-12-30');
  assert.equal(kolkataToday(new Date('2026-12-30T18:31:00Z')),'2026-12-31');
});
