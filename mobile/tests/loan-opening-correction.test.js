const test=require('node:test');const assert=require('node:assert/strict');
const {reviewOpeningCorrection}=require('../loanOpeningCorrection');
const loan={openingAccountId:1,currency:'INR',direction:'LENT',exactPrincipal:'100.00',exactOutstanding:'70.00'};
const account={id:1,currency:'INR',exactBalance:'50.00'};
test('review shows exact principal, outstanding and present cash delta',()=>{
  assert.deepEqual(reviewOpeningCorrection(loan,'120.00',account),{expectedPrincipal:'100.00',
    newPrincipal:'120.00',oldOutstanding:'70.00',correctedOutstanding:'90.00',accountDelta:'-20.00'});
  assert.equal(reviewOpeningCorrection({...loan,direction:'BORROWED'},'90.00',account).accountDelta,'-10.00');
});
test('review blocks stale account, negative outstanding and insufficient cash',()=>{
  for(const [item,value,source] of [[loan,'100.00',account],[loan,'20.00',account],
    [loan,'200.00',account],[loan,'120.00',{...account,currency:'USD'}],
    [{...loan,cancelled:true},'120.00',account]])
    assert.throws(()=>reviewOpeningCorrection(item,value,source));
});
