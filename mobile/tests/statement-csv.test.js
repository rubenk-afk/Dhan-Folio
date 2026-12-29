const {test}=require('node:test');
const assert=require('node:assert/strict');
const {parse,toReviewRows,compare,exportLedger}=require('../statementCsv');

const transaction={id:4,sourceAccountId:2,destinationAccountId:null,occurredAt:'2026-01-14T20:00:00Z',exactAmount:'12.50',description:'Sample shop'};
test('CSV compares exact account side, local date and amount without double matching',()=>{
  const rows=parse('date,description,debit,credit\r\n2026-01-15,"Sample, shop",12.50,\r\n2026-01-15,"Sample, shop",12.50,\r\n2026-01-16,Other,13.00,\r\n');
  assert.deepEqual(compare(rows,[transaction],2).map(r=>r.status),['possible match','duplicate','unmatched']);
  assert.equal(compare(rows.slice(0,1),[transaction],3)[0].status,'unmatched');
});
test('invalid statement data fails closed and CSV export escapes formula text',()=>{
  for(const csv of ['date,description,debit,credit\n2026-02-30,x,1,',
    'date,description,debit,credit\n2026-01-15,x,1,1',
    'date,description,debit,credit\n2026-01-15,x,1.001,',
    'date,description,debit,credit\n2026-01-15,"x,1,']) assert.throws(()=>parse(csv));
  const exported=exportLedger([{...transaction,description:'=IMPORT("x")'}],2);
  assert.match(exported,/"'=IMPORT\(""x""\)"/);
  assert.equal(parse(exported)[0].debit,'12.50');
});
test('server review payload preserves exact debit or credit with no empty opposite side',()=>{
  assert.deepEqual(toReviewRows('date,description,debit,credit\n2026-01-15,Debit,12.50,\n2026-01-16,Credit,,7.00'),[
    {date:'2026-01-15',description:'Debit',debit:'12.50'},
    {date:'2026-01-16',description:'Credit',credit:'7.00'}]);
});
