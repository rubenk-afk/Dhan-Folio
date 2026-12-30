function reversibleLoanEvents(rows){
  const reversed=new Set(rows.filter(event=>event.kind==='REVERSAL')
    .map(event=>event.reversesEventId));
  return rows.filter(event=>['REPAY','INTEREST'].includes(event.kind) && !reversed.has(event.id));
}

function cancellableOpening(rows){
  return rows.length===1 && rows[0].kind==='OPEN'?rows[0]:null;
}

module.exports={reversibleLoanEvents,cancellableOpening};
