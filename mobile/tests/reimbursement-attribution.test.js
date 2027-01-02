const test=require('node:test');
const assert=require('node:assert/strict');
const {reportText}=require('../reportText');

test('cash-month repayment breakdown exports categorized and unallocated amounts without changing totals',()=>{
  const report={year:2027,month:1,income:'40.00',grossSpending:'0.00',refunds:'0.00',
    netSpending:'0.00',savings:'40.00',savingsRate:'100.00',categories:[],merchants:[],trend:[],
    reimbursements:{received:'40.00',paid:'0.00',receivedByCategory:[{name:'Meals',amount:'25.00'}],
      paidByCategory:[],unallocatedReceived:'15.00',unallocatedPaid:'0.00'}};
  const text=reportText(report,'INR');
  assert.match(text,/Received  40\.00/);
  assert.match(text,/Received · Meals  25\.00/);
  assert.match(text,/Received · unallocated  15\.00/);
  assert.match(text,/budgets are unchanged/);
});
