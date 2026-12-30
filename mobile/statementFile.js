const statement=require('./statementCsv');

const MAX_CSV_BYTES=1_000_000;
const CSV_TYPES=new Set(['text/csv','application/csv','text/plain','application/vnd.ms-excel','application/octet-stream']);

function boundedSize(value){
  if(value==null)return null;
  if(!Number.isSafeInteger(value) || value<1 || value>MAX_CSV_BYTES)
    throw Error('Choose a nonempty CSV file no larger than 1 MB.');
  return value;
}

async function readPickedStatement(result,{web=false,NativeFile}={}){
  if(!result || result.canceled)return null;
  if(!Array.isArray(result.assets) || result.assets.length!==1)
    throw Error('Choose one CSV file.');
  const asset=result.assets[0];
  if(typeof asset?.name!=='string' || !/^[^/\\\x00-\x1f]+\.csv$/i.test(asset.name))
    throw Error('Choose a file whose name ends in .csv.');
  if(asset.mimeType && !CSV_TYPES.has(asset.mimeType.toLowerCase()))
    throw Error('Choose a CSV text file, not another document type.');
  boundedSize(asset.size);
  const file=web?(asset.file||result.output?.[0]):new NativeFile(asset.uri);
  if(!file || typeof file.text!=='function')throw Error('This file could not be read on this device.');
  if(boundedSize(file.size)==null && boundedSize(asset.size)==null)
    throw Error('The selected file size is unknown. Choose a local CSV file.');
  const text=await file.text();
  if(typeof text!=='string' || text.length>MAX_CSV_BYTES || /[\u0000\uFFFD]/.test(text))
    throw Error('Choose a UTF-8 CSV text file no larger than 1 MB.');
  const inspected=statement.inspect(text);
  return {name:asset.name,text,inspected};
}

module.exports={MAX_CSV_BYTES,readPickedStatement};
