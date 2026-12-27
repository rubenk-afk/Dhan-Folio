const MONEY=/^[1-9]\d{0,16}(?:\.\d{1,2})?$/;
const ADDRESS=/^[A-Za-z0-9._-]{2,80}@[A-Za-z0-9.-]{2,80}$/;
const QR_KEYS=new Set(['pa','pn','am','cu','tr','tn','mc']);
function parseRecipient(raw) {
  const value=String(raw||'').trim();
  if(!/^upi:\/\//i.test(value)) {
    if(!ADDRESS.test(value)||value.includes('..'))throw Error('Enter a valid UPI ID or payment QR text.');
    return {address:value,name:'',fixedAmount:null,reference:null,qr:null};
  }
  let url;
  try{url=new URL(value);}catch{throw Error('Invalid UPI QR payload.');}
  if(url.protocol!=='upi:'||url.hostname!=='pay'||url.username||url.password||url.hash||!url.search)
    throw Error('Only UPI payment QR payloads are supported.');
  const fields=new Map();
  for(const [key,entry] of url.searchParams) {
    if(!QR_KEYS.has(key)||fields.has(key))throw Error('This QR contains unsupported or repeated payment fields. Use your UPI app to scan it.');
    fields.set(key,entry);
  }
  const address=fields.get('pa')||'',name=fields.get('pn')||'';
  if(!ADDRESS.test(address)||address.includes('..')||!name||name.length>80||/[\x00-\x1f]/.test(name))
    throw Error('This QR needs a valid payee and name. Use your UPI app to scan it.');
  if(fields.get('cu')!=='INR')throw Error('Only INR payment QR payloads are supported.');
  if(fields.has('am')&&!MONEY.test(fields.get('am')))throw Error('This QR has an invalid fixed amount.');
  if(fields.has('tr')&&(!fields.get('tr')||fields.get('tr').length>80))throw Error('This QR has an invalid reference.');
  if(fields.has('mc')&&(!/^\d{4}$/.test(fields.get('mc'))||!fields.get('tr')))
    throw Error('This merchant QR needs a valid transaction reference. Use your UPI app to scan it.');
  return {address,name,fixedAmount:fields.get('am')||null,reference:fields.get('tr')||null,qr:value};
}
function paymentUrl(recipient,amount) {
  if(!MONEY.test(amount))throw Error('Enter a positive INR amount.');
  if(recipient.qr){
    if(recipient.fixedAmount&&recipient.fixedAmount!==amount)throw Error('The fixed QR amount cannot be changed.');
    return recipient.fixedAmount?recipient.qr:recipient.qr+'&am='+encodeURIComponent(amount);
  }
  return 'upi://pay?'+new URLSearchParams({pa:recipient.address,pn:recipient.address,am:amount,cu:'INR'}).toString();
}
module.exports={parseRecipient,paymentUrl};
