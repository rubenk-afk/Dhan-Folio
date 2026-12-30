const {test}=require('node:test');
const assert=require('node:assert/strict');
const {MAX_CSV_BYTES,readPickedStatement}=require('../statementFile');

const csv='When,Memo,Money out,Money in\n2026-01-15,Fictional tea,12.50,';
const asset=(overrides={})=>({name:'fictional.csv',mimeType:'text/csv',size:csv.length,
  file:{size:csv.length,text:async()=>csv},...overrides});

test('web CSV selection remains local and retains explicit column mapping',async()=>{
  const chosen=await readPickedStatement({canceled:false,assets:[asset()]},{web:true});
  assert.equal(chosen.text,csv);
  assert.deepEqual(chosen.inspected,{headers:['When','Memo','Money out','Money in'],count:1});
  assert.equal(await readPickedStatement({canceled:true,assets:null},{web:true}),null);
});

test('native CSV selection reads a bounded local file',async()=>{
  const chosen=await readPickedStatement({canceled:false,assets:[asset({file:undefined,uri:'file:///fictional.csv'})]},
    {NativeFile:class{constructor(uri){assert.equal(uri,'file:///fictional.csv');this.size=csv.length;}async text(){return csv;}}});
  assert.equal(chosen.name,'fictional.csv');
});

test('CSV picker rejects other types, oversize, missing size and malformed text',async()=>{
  const choose=a=>readPickedStatement({canceled:false,assets:[asset(a)]},{web:true});
  await assert.rejects(choose({name:'bank.pdf'}),/ends in .csv/);
  await assert.rejects(choose({mimeType:'application/pdf'}),/CSV text file/);
  await assert.rejects(choose({size:MAX_CSV_BYTES+1}),/no larger than 1 MB/);
  await assert.rejects(choose({size:null,file:{size:null,text:async()=>csv}}),/size is unknown/);
  await assert.rejects(choose({file:{size:csv.length,text:async()=>csv+'\u0000'}}),/UTF-8 CSV/);
  await assert.rejects(choose({file:{size:csv.length,text:async()=>csv+'\uFFFD'}}),/UTF-8 CSV/);
  await assert.rejects(choose({file:{size:csv.length,text:async()=> 'When,Memo,Money out,Money in'}}),/1 to 500 rows/);
  await assert.rejects(readPickedStatement({canceled:false,assets:[asset(),asset()]},{web:true}),/one CSV/);
});
