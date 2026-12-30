const {decimal}=require('./money');

function cents(value) {
  const normalized=decimal(String(value||''),true);
  if(!normalized) throw Error('Invalid recorded refund amount. Refresh this expense.');
  const [whole,fraction]=normalized.split('.');
  return BigInt(whole)*100n+BigInt(fraction);
}

function display(value){return (value/100n).toString()+'.'+(value%100n).toString().padStart(2,'0');}

function refunded(refunds){return display(refunds.reduce((sum,row)=>sum+cents(row.exactAmount||row.amount),0n));}

function remaining(original,refunds) {
  const used=refunds.reduce((sum,row)=>sum+cents(row.exactAmount||row.amount),0n);
  const left=cents(original)-used;
  if(left<0n) throw Error('Refund history exceeds the original expense. Refresh before continuing.');
  return display(left);
}

function reviewedAmount(input,original,refunds) {
  const amount=decimal(String(input||''));
  if(!amount) throw Error('Enter a positive refund amount with up to two decimal places.');
  if(cents(amount)>cents(remaining(original,refunds)))
    throw Error('Refund exceeds the remaining expense amount.');
  return amount;
}

function foreignQuote(input,originalLedger,originalNative,refunds){
  const nativeAmount=decimal(String(input||''));
  if(!nativeAmount)throw Error('Enter a positive native refund amount with up to two decimals.');
  const totalNative=cents(originalNative),totalLedger=cents(originalLedger);
  const usedNative=refunds.reduce((sum,row)=>sum+cents(row.exactNativeAmount||row.nativeAmount),0n);
  const usedLedger=refunds.reduce((sum,row)=>sum+cents(row.exactAmount||row.amount),0n);
  const nextNative=usedNative+cents(nativeAmount);
  if(nextNative>totalNative)throw Error('Refund exceeds the remaining native expense amount.');
  const cumulative=nextNative===totalNative?totalLedger:(totalLedger*nextNative+totalNative/2n)/totalNative;
  const ledger=cumulative-usedLedger;
  if(ledger<=0n || ledger>totalLedger-usedLedger)
    throw Error('This native refund is too small for a reporting value. Combine it with a later receipt.');
  return {nativeAmount,amount:display(ledger),remainingNative:display(totalNative-nextNative),
    remainingLedger:display(totalLedger-cumulative)};
}

module.exports={remaining,reviewedAmount,refunded,foreignQuote};
