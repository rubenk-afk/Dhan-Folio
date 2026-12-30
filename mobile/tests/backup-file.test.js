const {test}=require('node:test');
const assert=require('node:assert/strict');
const {MAX_BACKUP_BYTES,readPickedBackup}=require('../backupFile');

const content=JSON.stringify({format:'dhan-folio-encrypted-backup',version:1,ciphertext:'fictional'});
const asset=(overrides={})=>({name:'fictional-backup.json',mimeType:'application/json',size:content.length,
  file:{size:content.length,text:async()=>content},...overrides});
const choose=a=>readPickedBackup({canceled:false,assets:[asset(a)]},{web:true});

test('selected encrypted backup stays local until explicit preview',async()=>{
  const selected=await choose();
  assert.equal(selected.name,'fictional-backup.json');
  assert.equal(selected.text,content);
  assert.equal(await readPickedBackup({canceled:true,assets:null},{web:true}),null);
});

test('native backup selection reads a bounded local file',async()=>{
  const selected=await readPickedBackup({canceled:false,assets:[asset({file:undefined,uri:'file:///fictional.json'})]},
    {NativeFile:class{constructor(uri){assert.equal(uri,'file:///fictional.json');this.size=content.length;}async text(){return content;}}});
  assert.equal(selected.text,content);
});

test('backup picker rejects oversized, unknown, wrong-type and corrupt files',async()=>{
  await assert.rejects(choose({name:'fictional.pdf'}),/ends in .json/);
  await assert.rejects(choose({mimeType:'application/pdf'}),/JSON text file/);
  await assert.rejects(choose({size:MAX_BACKUP_BYTES+1}),/40 MB/);
  await assert.rejects(choose({size:null,file:{size:null,text:async()=>content}}),/size is unknown/);
  await assert.rejects(choose({file:{size:content.length,text:async()=>'{broken'}}),/not valid JSON/);
  await assert.rejects(choose({file:{size:content.length,text:async()=>'{"format":"other"}'}}),/Dhan Folio encrypted backup/);
  await assert.rejects(choose({file:{size:content.length,text:async()=>content+'\u0000'}}),/UTF-8 JSON/);
});
