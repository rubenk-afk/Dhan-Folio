const {test}=require('node:test');
const assert=require('node:assert/strict');
const {inspect,parse,toReviewRows,compare,exportLedger}=require('../statementCsv');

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
test('explicit column mapping accepts reordered names and ignores reviewed extra columns',()=>{
  const csv='Memo,Credit INR,When,Unused,Debit INR\nShop,,2026-01-15,x,12.50\nPay,7.00,2026-01-16,y,';
  assert.deepEqual(inspect(csv),{headers:['Memo','Credit INR','When','Unused','Debit INR'],count:2});
  assert.deepEqual(toReviewRows(csv,{date:2,description:0,debit:4,credit:1}),[
    {date:'2026-01-15',description:'Shop',debit:'12.50'},
    {date:'2026-01-16',description:'Pay',credit:'7.00'}]);
  assert.throws(()=>parse(csv),/Expected columns/);
});
test('mapping rejects duplicate roles, ambiguous amounts, malformed dates and uneven rows',()=>{
  const csv='Memo,In,When,Out\nShop,,2026-01-15,12.50';
  const mapping={date:2,description:0,debit:3,credit:1};
  assert.throws(()=>toReviewRows(csv,{...mapping,credit:3}),/four different/);
  assert.throws(()=>toReviewRows('Memo,In,When,Out\nShop,2.00,2026-01-15,12.50',mapping),/either debit or credit/);
  assert.throws(()=>toReviewRows('Memo,In,When,Out\nShop,,15-01-2026,12.50',mapping),/Invalid date/);
  assert.throws(()=>toReviewRows('Memo,In,When,Out\nShop,,2026-01-15,12.50,extra',mapping),/different number/);
  assert.throws(()=>inspect('Memo,In,When,Out'),/1 to 500 rows/);
});

const dayFirst={description:0,date:1,credit:2,debit:3,dateFormat:'DD/MM/YYYY'};
const sampleDate=d=>'Memo,Date,In,Out\nTea,'+d+',,12.50';
test('day-first review normalizes ambiguous dates only with explicit format',()=>{
  const iso=toReviewRows(sampleDate('2026-04-03'),{...dayFirst,dateFormat:'YYYY-MM-DD'});
  assert.deepEqual(toReviewRows(sampleDate('03/04/2026'),dayFirst),iso);
  assert.throws(()=>toReviewRows(sampleDate('03/04/2026'),{...dayFirst,dateFormat:undefined}),/Invalid date/);
});
test('day-first rejects mixed and impossible dates and preserves leap days',()=>{
  assert.equal(toReviewRows(sampleDate('29/02/2024'),dayFirst)[0].date,'2024-02-29');
  for(const d of ['29/02/2025','31/04/2026','1/1/2026','12/31/2026','01/01/0000','2026-01-01'])
    assert.throws(()=>toReviewRows(sampleDate(d),dayFirst),/Invalid date on row 2/);
  assert.throws(()=>toReviewRows(sampleDate('31/12/2026')+'\nShop,2026-01-01,1,',dayFirst),/row 3/);
});
test('unsupported date formats are not guessed',()=>{
  assert.throws(()=>toReviewRows(sampleDate('2026-01-01'),{...dayFirst,dateFormat:'auto'}),/supported date/);
});

const signed={date:0,description:1,amount:2,amountMode:'SIGNED',negativeMeans:'DEBIT'};
test('signed amount uses only the reviewed column and explicit negative convention',()=>{
  const csv='Date,Description,Amount\n2026-01-15,Fictional tea,-12.50\n2026-01-16,Fictional pay,7.00';
  assert.deepEqual(inspect(csv),{headers:['Date','Description','Amount'],count:2});
  assert.deepEqual(toReviewRows(csv,signed),[
    {date:'2026-01-15',description:'Fictional tea',debit:'12.50'},
    {date:'2026-01-16',description:'Fictional pay',credit:'7.00'},
  ]);
  assert.deepEqual(toReviewRows(csv,{...signed,negativeMeans:'CREDIT'}),[
    {date:'2026-01-15',description:'Fictional tea',credit:'12.50'},
    {date:'2026-01-16',description:'Fictional pay',debit:'7.00'},
  ]);
});
test('signed amount rejects missing convention, duplicate columns and unsafe amount formats',()=>{
  const row=value=>'Date,Description,Amount\n2026-01-15,Item,'+value;
  assert.throws(()=>toReviewRows(row('-12.50'),{...signed,negativeMeans:null}),/negative amount means/);
  assert.throws(()=>toReviewRows(row('-12.50'),{...signed,amount:1}),/three different/);
  for(const value of ['+12.50','(12.50)','1,000.00','-0','0.00','-0.00','-12.345','--12.50','12.50 CR',''])
    assert.throws(()=>toReviewRows(row(value),signed),/amount|number of columns/i);
  assert.throws(()=>toReviewRows(row('-12.50')+'\n2026-01-16,Other,1.00,extra',signed),/different number/);
});

const marked={date:0,description:1,amount:2,direction:3,amountMode:'MARKER',markerPair:'DR/CR'};
test('amount plus direction marker maps only explicitly reviewed debit and credit labels',()=>{
  const csv='Date,Description,Amount,Type\n2026-01-15,Fictional tea,12.50,dr\n2026-01-16,Fictional pay,7.00, CR ';
  assert.deepEqual(toReviewRows(csv,marked),[
    {date:'2026-01-15',description:'Fictional tea',debit:'12.50'},
    {date:'2026-01-16',description:'Fictional pay',credit:'7.00'},
  ]);
  assert.deepEqual(toReviewRows(csv,{...marked,markerPair:'CR/DR'}),[
    {date:'2026-01-15',description:'Fictional tea',credit:'12.50'},
    {date:'2026-01-16',description:'Fictional pay',debit:'7.00'},
  ]);
  const named='Date,Description,Amount,Type\n2026-01-15,Tea,12.50,Debit';
  assert.deepEqual(toReviewRows(named,{...marked,markerPair:'DEBIT/CREDIT'}),[
    {date:'2026-01-15',description:'Tea',debit:'12.50'},
  ]);
});
test('direction-marker mapping rejects unknown labels, signed or zero amount and reused columns',()=>{
  const row=(amount,type)=>'Date,Description,Amount,Type\n2026-01-15,Item,'+amount+','+type;
  assert.throws(()=>toReviewRows(row('12.50','DR'),{...marked,markerPair:null}),/Choose which printed/);
  assert.throws(()=>toReviewRows(row('12.50','DR'),{...marked,direction:2}),/four different/);
  for(const marker of ['','D','UNKNOWN','DEBIT','CR/DR'])
    assert.throws(()=>toReviewRows(row('12.50',marker),marked),/Unknown direction marker/);
  for(const value of ['-12.50','+12.50','0','0.00','12.345','₹12.50'])
    assert.throws(()=>toReviewRows(row(value,'DR'),marked),/amount|nonnegative/i);
  assert.throws(()=>toReviewRows(row('12.50','DR')+'\n2026-01-16,Other,2.00',marked),/different number/);
});
