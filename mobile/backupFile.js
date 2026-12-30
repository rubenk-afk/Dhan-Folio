const {readPickedText}=require('./pickedTextFile');

const MAX_BACKUP_BYTES=40_000_000;
const JSON_TYPES=['application/json','text/json','text/plain','application/octet-stream'];

async function readPickedBackup(result,{web=false,NativeFile}={}){
  const file=await readPickedText(result,{web,NativeFile,extension:'json',mimeTypes:JSON_TYPES,maxBytes:MAX_BACKUP_BYTES});
  if(!file)return null;
  let envelope;
  try{envelope=JSON.parse(file.text);}catch{throw Error('The selected backup is not valid JSON.');}
  if(!envelope || Array.isArray(envelope) || envelope.format!=='dhan-folio-encrypted-backup')
    throw Error('Choose a Dhan Folio encrypted backup file.');
  return file;
}

module.exports={MAX_BACKUP_BYTES,readPickedBackup};
