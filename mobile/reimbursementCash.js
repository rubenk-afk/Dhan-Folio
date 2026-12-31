const {decimal}=require('./money');

function cents(value){
  const amount=decimal(String(value||''));
  if(!amount)return null;
  const [whole,fraction]=amount.split('.');
  return BigInt(whole)*100n+BigInt(fraction);
}

function cashCandidates(entries,accounts,payment,currency,partial,alreadyLinked=[],confirmedCaptures=[]){
  const required=payment.toParticipantKey==='OWNER' || payment.toFriendId===null?'INCOME':
    payment.fromParticipantKey==='OWNER' || payment.fromFriendId===null?'EXPENSE':null;
  const maximum=cents(payment.exactAmount);
  if(!required || maximum===null)return [];
  const ledgerAccounts=new Set(accounts.filter(a=>a.currency===currency).map(a=>a.id));
  const linked=new Set(alreadyLinked);
  const reviewed=new Map(confirmedCaptures.filter(c=>c.status==='CONFIRMED' && c.linkedTransactionId)
    .map(c=>[c.linkedTransactionId,c]));
  return entries.filter(t=>{
    const value=cents(t.exactAmount);
    const accountId=required==='INCOME'?t.destinationAccountId:t.sourceAccountId;
    const capture=reviewed.get(t.id);
    const eligibleSource=t.paymentSource==='MANUAL' || !partial && t.paymentSource==='UPI' && capture;
    return !linked.has(t.id) && t.type===required && eligibleSource && !t.categoryId && !t.nativeAmount &&
      ledgerAccounts.has(accountId) && value!==null && (partial?value<=maximum:value===maximum);
  }).map(t=>({...t,upiReview:reviewed.get(t.id)||null}));
}

module.exports={cashCandidates};
