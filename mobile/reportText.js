const summary=[['Income','income'],['Gross spending','grossSpending'],['Refunds received','refunds'],
  ['Net spending','netSpending'],['Net savings','savings']];
const period=(year,month)=>year+'-'+String(month).padStart(2,'0');

function reportText(r,currency){
  return ['Dhan Folio · '+period(r.year,r.month),'Cash flow · '+currency+' · Asia/Kolkata','',
    ...summary.map(([label,key])=>label+'  '+r[key]),
    'Savings rate  '+(r.savingsRate===null?'Unavailable':r.savingsRate+'%'),
    ...(r.reimbursements?['','Matched group repayments (already in cash flow)',
      'Received  '+r.reimbursements.received,'Paid  '+r.reimbursements.paid,
      ...(r.reimbursements.receivedByCategory?[
        'Cash-month categories are informational; budgets are unchanged',
        ...r.reimbursements.receivedByCategory.map(x=>'Received · '+x.name+'  '+x.amount),
        'Received · unallocated  '+r.reimbursements.unallocatedReceived,
        ...r.reimbursements.paidByCategory.map(x=>'Paid · '+x.name+'  '+x.amount),
        'Paid · unallocated  '+r.reimbursements.unallocatedPaid]:[])]:[]),
    ...(r.loanInterest?['','Net recorded loan interest including reversals (already in cash flow)',
      'Received  '+r.loanInterest.received,'Paid  '+r.loanInterest.paid]:[]),
    ...(r.personalCost?['','Personal cost · original purchase month',
      'Gross personal cost  '+r.personalCost.gross,
      'Refunds allocated to you  '+r.personalCost.purchasePeriodRefunds,
      'Net personal cost  '+r.personalCost.net]:[]),
    ...[['Net spending by category',r.categories],['Net spending by merchant',r.merchants]].flatMap(([label,rows])=>
      ['',label,...(rows.length?rows.map(x=>x.name+'  '+x.amount):['No spending or refunds'])]),
    '','Month | Income | Net spending',...r.trend.map(t=>[period(t.year,t.month),t.income,t.netSpending].join(' | '))].join('\n');
}

module.exports={summary,period,reportText};
