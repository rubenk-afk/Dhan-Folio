const {rupees}=require('./money');

function homeSpending(report,mode,year,month,blocked=false) {
  if(blocked || !report || report.year!==year || report.month!==month)return null;
  if(mode==='PERSONAL_SHARE') {
    if(typeof report.personalCost?.net!=='string')return null;
    return {title:'Your share of purchases',value:report.personalCost.net,
      explanation:'Shared bills use your split. Refunds correct the original purchase month; matched repayments do not add another purchase.'};
  }
  if(mode==='CASH_BASED') {
    if(typeof report.netSpending!=='string')return null;
    return {title:'Cash spending',value:report.netSpending,
      explanation:'Account expenses and refunds use the month cash moved. Matched repayments are already included; matching never moves cash again.'};
  }
  return null;
}

function spendingDisplay(selected,hidden,currency) {
  if(!selected)return null;
  if(hidden)return {text:'••••••',label:'Monthly spending amount hidden'};
  return {text:currency==='INR'?rupees(selected.value):currency+' '+selected.value,
    label:selected.title+' '+currency+' '+selected.value};
}

module.exports={homeSpending,spendingDisplay};
