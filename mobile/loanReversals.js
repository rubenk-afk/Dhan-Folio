function reversibleLoanEvents(rows){
  const reversed=new Set(rows.filter(event=>event.kind==='REVERSAL')
    .map(event=>event.reversesEventId));
  return rows.filter(event=>['REPAY','INTEREST'].includes(event.kind) && !reversed.has(event.id));
}

module.exports={reversibleLoanEvents};
