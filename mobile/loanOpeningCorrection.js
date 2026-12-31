const {decimal}=require('./money');
const cents=value=>{const [whole,part]=value.split('.');return BigInt(whole)*100n+BigInt(part);};
const display=value=>(value/100n).toString()+'.'+(value%100n).toString().padStart(2,'0');
function reviewOpeningCorrection(loan,newValue,account){
  const oldPrincipal=decimal(String(loan.exactPrincipal));
  const outstanding=decimal(String(loan.exactOutstanding),true);
  const newPrincipal=decimal(String(newValue));
  if(loan.cancelled || !oldPrincipal || !outstanding || !newPrincipal || newPrincipal===oldPrincipal)
    throw Error('Choose a different positive principal for an active loan.');
  if(account?.id!==loan.openingAccountId || account.currency!==loan.currency || account.archived)
    throw Error('The opening account is unavailable.');
  const change=cents(newPrincipal)-cents(oldPrincipal);
  const correctedOutstanding=cents(outstanding)+change;
  if(correctedOutstanding<0n)throw Error('The correction would make outstanding principal negative.');
  const accountDelta=loan.direction==='LENT'?-change:change;
  const balance=cents(decimal(String(account.exactBalance),true));
  if(balance+accountDelta<0n)throw Error('The opening account would have a negative balance.');
  return {expectedPrincipal:oldPrincipal,newPrincipal,oldOutstanding:outstanding,
    correctedOutstanding:display(correctedOutstanding),accountDelta:accountDelta<0n?'-'+display(-accountDelta):'+'+display(accountDelta)};
}
module.exports={reviewOpeningCorrection};
