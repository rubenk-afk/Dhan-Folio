const statement=require('./statementCsv');
const {readPickedText}=require('./pickedTextFile');

const MAX_CSV_BYTES=1_000_000;
const CSV_TYPES=['text/csv','application/csv','text/plain','application/vnd.ms-excel','application/octet-stream'];

async function readPickedStatement(result,{web=false,NativeFile}={}){
  const file=await readPickedText(result,{web,NativeFile,extension:'csv',mimeTypes:CSV_TYPES,maxBytes:MAX_CSV_BYTES});
  return file?{...file,inspected:statement.inspect(file.text)}:null;
}

module.exports={MAX_CSV_BYTES,readPickedStatement};
