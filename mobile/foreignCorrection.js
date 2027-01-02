const {decimal}=require('./money');
const SCALE=10n**12n;
function cents(value){const [whole,fraction]=value.split('.');return BigInt(whole)*100n+BigInt(fraction);}
function ledgerFromNative(nativeAmount,rate){
  const native=decimal(String(nativeAmount));
  if(!native || !/^\d{1,12}(\.\d{1,12})?$/.test(String(rate)) || !/[1-9]/.test(String(rate)))
    throw Error('Enter a positive native amount and an explicit rate with up to 12 decimal places.');
  const [whole,fraction='']=String(rate).split('.');
  const scaled=BigInt(whole)*SCALE+BigInt(fraction.padEnd(12,'0'));
  const ledgerCents=(cents(native)*scaled+SCALE/2n)/SCALE;
  if(ledgerCents<1n || ledgerCents>9999999999999999999n)
    throw Error('The reporting amount is outside the supported range.');
  return {nativeAmount:native,amount:(ledgerCents/100n).toString()+'.'+(ledgerCents%100n).toString().padStart(2,'0')};
}
function kolkataDate(instant){
  const parts=new Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'})
    .formatToParts(new Date(instant));
  const value=Object.fromEntries(parts.map(part=>[part.type,part.value]));
  return value.year+'-'+value.month+'-'+value.day;
}
function reviewForeignCorrection(txn,accounts,ledgerCurrency,form){
  if(!txn?.nativeAmount || txn.paymentSource!=='MANUAL' || !['EXPENSE','INCOME'].includes(txn.type))
    throw Error('Choose an active manual foreign income or expense.');
  const account=accounts.find(item=>String(item.id)===String(form.accountId) && !item.archived && item.type!=='CREDIT_CARD');
  if(!account || account.currency!==txn.nativeCurrency || account.currency===ledgerCurrency)
    throw Error('Choose an active account in the original foreign currency.');
  const calculated=ledgerFromNative(form.nativeAmount,form.ledgerPerNative);
  const amount=decimal(String(form.amount));
  if(!amount || amount!==calculated.amount)
    throw Error('The reporting amount must equal native amount × manual rate, rounded to cents.');
  const date=String(form.conversionDate||'');
  const parsed=new Date(date+'T00:00:00Z');
  if(!/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isFinite(parsed.valueOf()) ||
      parsed.toISOString().slice(0,10)!==date || date<'1900-01-01' || date>kolkataDate(txn.occurredAt))
    throw Error('Choose a valid rate date on or before the original transaction date.');
  return {accountId:account.id,nativeAmount:calculated.nativeAmount,amount,
    ledgerPerNative:String(form.ledgerPerNative),conversionDate:date};
}
module.exports={ledgerFromNative,reviewForeignCorrection};
