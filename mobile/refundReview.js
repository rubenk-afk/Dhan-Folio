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

module.exports={remaining,reviewedAmount,refunded};
