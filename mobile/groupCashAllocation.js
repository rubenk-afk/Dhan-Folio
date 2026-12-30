const {decimal}=require('./money');

function cents(value){
  const amount=decimal(String(value||''));
  if(!amount)return null;
  const [whole,fraction]=amount.split('.');
  return BigInt(whole)*100n+BigInt(fraction);
}
function formatted(value){return (value/100n).toString()+'.'+(value%100n).toString().padStart(2,'0');}
function allocationCandidates(entries,accounts,totals,currency){
  const accountIds=new Set(accounts.filter(a=>a.currency===currency).map(a=>a.id));
  return entries.filter(entry=>{
    const account=entry.type==='INCOME'?entry.destinationAccountId:entry.sourceAccountId;
    return (entry.type==='INCOME'||entry.type==='EXPENSE') && entry.paymentSource==='MANUAL' &&
      !entry.categoryId && !entry.nativeAmount && accountIds.has(account) && cents(entry.exactAmount)!==null;
  }).map(entry=>{
    const allocated=cents(totals[entry.id])||0n;
    const remaining=cents(entry.exactAmount)-allocated;
    return {...entry,allocated:formatted(allocated),remaining:formatted(remaining),remainingCents:remaining};
  }).filter(entry=>entry.remainingCents>0n);
}
module.exports={cents,formatted,allocationCandidates};
