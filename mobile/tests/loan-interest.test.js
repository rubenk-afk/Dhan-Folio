const {test}=require('node:test');
const assert=require('node:assert/strict');
const {reportText}=require('../reportText');

test('export labels paid and received interest already included in cash flow',()=>{
  const report={year:2026,month:12,income:'12.50',grossSpending:'7.25',refunds:'0.00',
    netSpending:'7.25',savings:'5.25',savingsRate:'42.00',
    reimbursements:{received:'0.00',paid:'0.00'},loanInterest:{received:'12.50',paid:'7.25'},
    personalCost:{gross:'7.25',purchasePeriodRefunds:'0.00',net:'7.25'},
    categories:[],merchants:[],trend:[]};
  const text=reportText(report,'INR');
  assert.match(text,/Net recorded loan interest including reversals \(already in cash flow\)\nReceived  12\.50\nPaid  7\.25/);
  assert.match(text,/Net savings  5\.25/);
});
