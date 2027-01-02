// Run against Start Lesson 11.command with an isolated fictional lesson database.
// All requests stay on loopback; no real email, payment or existing ledger is used.
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const statement = require('../statementCsv');
const {readPickedBackup}=require('../backupFile');
const {OfflineLedger}=require('../offlineCore');

const api = process.env.FOLIO_SMOKE_API || 'http://127.0.0.1:8092/api/';
const inbox = process.env.FOLIO_SMOKE_INBOX || 'http://127.0.0.1:8025/api/v1/';
const web = process.env.FOLIO_SMOKE_WEB || 'http://127.0.0.1:8081/';
const origin = process.env.FOLIO_SMOKE_ORIGIN || web.replace(/\/$/, '');
const email = randomUUID() + '@example.invalid';
const password = randomUUID() + 'Ab1!';
let token;

async function request(path, method = 'GET', body, expected = 200) {
  const response = await fetch(api + path, {
    method,
    headers: {
      'Content-Type': 'application/json',
      'X-Folio-Client': 'web',
      Origin: origin,
      ...(token ? {Authorization: 'Bearer ' + token} : {}),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  assert.equal(response.status, expected, path + ' HTTP ' + response.status + ' ' + (response.status===expected?'':await response.text()));
  return response.status === 204 ? null : response.json();
}

async function confirmationCode() {
  for (let attempt = 0; attempt < 30; attempt++) {
    const listing = await (await fetch(inbox + 'messages')).json();
    const letter = listing.messages?.find(message =>
      message.To.some(recipient => recipient.Address === email));
    if (letter) {
      const full = await (await fetch(inbox + 'message/' + letter.ID)).json();
      const code = full.HTML.match(/letter-spacing:5px">([0-9]{6})<\/p>/)?.[1];
      assert.ok(code, 'Fictional confirmation code was missing');
      return code;
    }
    await new Promise(resolve => setTimeout(resolve, 100));
  }
  throw Error('Fictional confirmation email was missing from local Mailpit');
}

async function main() {
  const page = await fetch(web);
  assert.equal(page.status, 200, 'Lesson 11 web entry point');
  await request('accounts', 'GET', undefined, 401);
  await request('auth/supabase/signup', 'POST',
    {name: 'Lesson 11 fixture', email, password}, 204);
  const code = await confirmationCode();
  token = (await request('auth/supabase/verify', 'POST', {email, code})).accessToken;
  assert.ok(token, 'Verified session was missing');

  await request('profile/onboarding', 'POST', {
    preferences: {name: 'Lesson 11 fixture', reimbursementMode: 'CASH_BASED', hideBalances: false},
    currency: 'INR', bankName: 'Fictional bank', bankBalance: '1000.00', cashBalance: '0.00',
  });
  const bank = (await request('accounts')).find(account => account.name === 'Fictional bank');
  assert.ok(bank, 'Onboarding bank account was missing');

  const recurring=(await request('recurring','POST',{
    clientRequestId:randomUUID(),title:'Fictional draft bill',type:'EXPENSE',amount:'5.00',
    sourceAccountId:bank.id,destinationAccountId:null,categoryId:null,
    firstDate:'2099-01-01',frequency:'MONTHLY',reminderDays:0,autoPost:false,
  }));
  await request('recurring/'+recurring.id,'PATCH',{paused:true});
  const correction={expectedRevision:0,title:'Corrected fictional bill',type:'EXPENSE',amount:'7.50',
    sourceAccountId:bank.id,destinationAccountId:null,categoryId:null,
    firstDate:'2099-01-02',frequency:'WEEKLY',reminderDays:3,autoPost:false};
  const edited=await request('recurring/'+recurring.id,'PUT',correction);
  assert.equal(edited.revision,1);assert.equal(edited.nextDate,'2099-01-02');
  assert.equal(edited.paused,true);assert.equal(edited.editable,true);
  await request('recurring/'+recurring.id,'PUT',correction,409);
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,'1000.00');

  const today=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
  const tomorrow=new Date(Date.parse(today+'T00:00:00Z')+86400000).toISOString().slice(0,10);
  const historical=await request('recurring','POST',{clientRequestId:randomUUID(),title:'Fictional old rent',
    type:'EXPENSE',amount:'2.00',sourceAccountId:bank.id,destinationAccountId:null,categoryId:null,
    firstDate:today,frequency:'DAILY',reminderDays:0,autoPost:false});
  await request('recurring/'+historical.id+'/occurrences','POST',{date:today,action:'SKIP'});
  const paused=await request('recurring/'+historical.id,'PATCH',{paused:true});
  assert.equal(paused.canSucceed,true);
  const successorRequest={expectedRevision:paused.revision,plan:{clientRequestId:randomUUID(),
    title:'Fictional new rent',type:'EXPENSE',amount:'3.00',sourceAccountId:bank.id,
    destinationAccountId:null,categoryId:null,firstDate:tomorrow,frequency:'DAILY',reminderDays:0,autoPost:true}};
  const successor=await request('recurring/'+historical.id+'/successor','POST',successorRequest);
  assert.equal(successor.paused,true);assert.equal(successor.replacesPlanId,historical.id);
  assert.equal((await request('recurring/'+historical.id+'/successor','POST',successorRequest)).id,successor.id);
  await request('recurring/'+historical.id,'PATCH',{paused:false},409);
  assert.equal((await request('recurring/'+historical.id+'/history'))[0].action,'SKIP');
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,'1000.00');

  const loanId = (await request('loans', 'POST', {
    requestId: randomUUID(), accountId: bank.id, direction: 'LENT',
    party: 'Fictional friend', amount: '100.00',
  })).id;
  await request('loans/' + loanId + '/repay', 'POST',
    {requestId: randomUUID(), accountId: bank.id, amount: '30.00'});
  await request('loans/' + loanId + '/interest', 'POST',
    {requestId: randomUUID(), accountId: bank.id, amount: '5.00'});
  const eventsPath = 'loans/' + loanId + '/events';
  const events = await request(eventsPath);
  const older = events.find(event => event.kind === 'REPAY');
  assert.ok(older && events.at(-1).kind === 'INTEREST', 'Repayment must precede interest');
  const reversalPath = eventsPath + '/' + older.id + '/reverse';
  const key = randomUUID();
  await request(reversalPath, 'POST', {requestId: key});
  await request(reversalPath, 'POST', {requestId: key});
  await request(reversalPath, 'POST', {requestId: randomUUID()}, 409);
  const finalEvents = await request(eventsPath);
  assert.equal(finalEvents.filter(event => event.kind === 'REVERSAL').length, 1);
  assert.equal((await request('loans')).find(loan => loan.id === loanId).exactOutstanding, '100.00');
  assert.equal((await request('accounts')).find(account => account.id === bank.id).exactBalance, '905.00');

  const beforeCorrection=(await request('accounts')).find(account=>account.id===bank.id).exactBalance;
  const openingLoan=(await request('loans','POST',{
    requestId:randomUUID(),accountId:bank.id,direction:'LENT',party:'Fictional mistaken opening',amount:'10.00',
  })).id;
  const cancelPath='loans/'+openingLoan+'/cancel-opening';
  const cancel={requestId:randomUUID()};
  await request(cancelPath,'POST',cancel);
  await request(cancelPath,'POST',cancel);
  await request(cancelPath,'POST',{requestId:randomUUID()},409);
  assert.equal((await request('loans')).find(loan=>loan.id===openingLoan).cancelled,true);
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,beforeCorrection);
  await request('loans/'+openingLoan+'/interest','POST',{
    requestId:randomUUID(),accountId:bank.id,amount:'1.00',
  },409);

  const loanWithHistory=(await request('loans','POST',{requestId:randomUUID(),accountId:bank.id,
    direction:'BORROWED',party:'Fictional corrected opening',amount:'10.00'})).id;
  await request('loans/'+loanWithHistory+'/interest','POST',
    {requestId:randomUUID(),accountId:bank.id,amount:'1.00'});
  const interestEvent=(await request('loans/'+loanWithHistory+'/events')).find(event=>event.kind==='INTEREST');
  const openingCorrection={requestId:randomUUID(),expectedLastEventId:interestEvent.id,
    expectedPrincipal:'10.00',newPrincipal:'12.00'};
  await request('loans/'+loanWithHistory+'/correct-opening','POST',openingCorrection);
  await request('loans/'+loanWithHistory+'/correct-opening','POST',openingCorrection);
  await request('loans/'+loanWithHistory+'/correct-opening','POST',
    {...openingCorrection,requestId:randomUUID()},409);
  assert.equal((await request('loans')).find(loan=>loan.id===loanWithHistory).exactOutstanding,'12.00');
  await request('loans/'+loanWithHistory+'/repay','POST',
    {requestId:randomUUID(),accountId:bank.id,amount:'12.00'});
  await request('loans/'+loanWithHistory+'/events/'+interestEvent.id+'/reverse','POST',{requestId:randomUUID()});
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,beforeCorrection);

  const date = new Date(Date.parse(today+'T00:00:00Z')-86400000).toISOString().slice(0,10);
  const csv = 'Booked,Details,Amount,Type\n' + date + ',Fictional tea,12.50,DR';
  const mapped = statement.toReviewRows(csv, {date: 0, description: 1, amount: 2,direction:3,
    amountMode: 'MARKER', markerPair: 'DR/CR'});
  const review = await request('statements/review', 'POST', {accountId: bank.id, rows: mapped});
  assert.equal(review.rows[0].status, 'UNMATCHED');
  assert.equal((await request('accounts')).find(account => account.id === bank.id).exactBalance, '905.00');
  const selection = [{line: review.rows[0].line, type: 'EXPENSE', categoryId: null}];
  await request('statements/confirm', 'POST', {reviewToken: review.reviewToken, selections: selection});
  await request('statements/confirm', 'POST', {reviewToken: review.reviewToken, selections: selection});
  assert.equal((await request('accounts')).find(account => account.id === bank.id).exactBalance, '892.50');
  const repeated = await request('statements/review', 'POST', {accountId: bank.id, rows: mapped});
  assert.equal(repeated.rows[0].status, 'ALREADY_POSTED');

  const existing=(await request('transactions','POST',{type:'EXPENSE',amount:'4.00',sourceAccountId:bank.id,
    description:'Fictional stationery',occurredAt:date+'T06:30:00Z',clientRequestId:randomUUID()},201)).id;
  const matchRows=[{date,description:'Different bank wording for stationery',debit:'4.00'}];
  const matchPreview=await request('statements/review','POST',{accountId:bank.id,rows:matchRows});
  assert.equal(matchPreview.rows[0].status,'POSSIBLE_MATCH');
  assert.equal(matchPreview.rows[0].candidateTransactionId,existing);
  const balanceBeforeMatch=(await request('accounts')).find(account=>account.id===bank.id).exactBalance;
  const matchRequest={reviewToken:matchPreview.reviewToken,line:matchPreview.rows[0].line,
    transactionId:existing,expectedRevision:matchPreview.rows[0].candidateRevision};
  assert.equal((await request('statements/match','POST',matchRequest)).status,'MATCHED');
  assert.equal((await request('statements/match','POST',matchRequest)).status,'ALREADY_MATCHED');
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,balanceBeforeMatch);
  const linkedPreview=await request('statements/review','POST',{accountId:bank.id,rows:matchRows});
  assert.equal(linkedPreview.rows[0].status,'ALREADY_MATCHED');
  const undo={reviewToken:linkedPreview.reviewToken,line:linkedPreview.rows[0].line,
    transactionId:existing,expectedRevision:linkedPreview.rows[0].candidateRevision,
    requestId:randomUUID(),note:'Fictional wrong bank row match'};
  assert.equal((await request('statements/unmatch','POST',undo)).status,'UNLINKED');
  assert.equal((await request('statements/unmatch','POST',undo)).status,'ALREADY_UNLINKED');
  const blocked=await request('statements/review','POST',{accountId:bank.id,rows:matchRows});
  assert.equal(blocked.rows[0].status,'UNLINKED_REVIEW_REQUIRED');
  assert.equal(blocked.rows[0].candidateTransactionId,existing);
  await request('statements/confirm','POST',{reviewToken:blocked.reviewToken,
    selections:[{line:blocked.rows[0].line,type:'EXPENSE'}]},409);
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,balanceBeforeMatch);
  const relink={reviewToken:blocked.reviewToken,line:blocked.rows[0].line,
    transactionId:existing,expectedRevision:blocked.rows[0].candidateRevision,requestId:randomUUID()};
  assert.equal((await request('statements/relink','POST',relink)).status,'RELINKED');
  assert.equal((await request('statements/relink','POST',relink)).status,'ALREADY_RELINKED');
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,balanceBeforeMatch);

  const usd = (await request('accounts', 'POST',
    {name: 'Fictional USD', type: 'BANK', currency: 'USD', initialBalance: '10.00'}, 201)).id;
  const stored=new Map();
  const offlineStorage={read:async key=>structuredClone(stored.get(key)||null),
    write:async(key,value)=>stored.set(key,structuredClone(value)),erase:async key=>stored.delete(key)};
  let loseMutationReply=false;
  const offlineApi={request:async(path,_session,payload,method)=>{
    const result=await request(path,method||'GET',payload,method?204:200);
    if(method && loseMutationReply){loseMutationReply=false;throw Object.assign(Error('Fictional lost reply'),{status:0});}
    return result;
  },dashboard:async()=>request('dashboard'),
    record:async(_session,body)=>request('transactions','POST',body,201)};
  const offlineLedger=new OfflineLedger(offlineStorage,offlineApi,action=>action());
  const currentSession=(await request('profile/sessions'))[0];
  const ownerId=(await request('profile')).id;
  await offlineLedger.connect({sessionId:currentSession.id});
  const offlineForeign=(type,key)=>({type,description:'Fictional queued foreign '+type,
    amount:'80.25',nativeAmount:'1.00',ledgerPerNative:'80.25',conversionDate:date,
    occurredAt:new Date().toISOString(),paymentSource:'MANUAL',clientRequestId:key,
    ...(type==='EXPENSE'?{sourceAccountId:usd}:{destinationAccountId:usd})});
  await offlineLedger.enqueue(ownerId,offlineForeign('EXPENSE',randomUUID()));
  await offlineLedger.enqueue(ownerId,offlineForeign('INCOME',randomUUID()));
  assert.equal((await offlineLedger.sync(ownerId,{sessionId:currentSession.id})).pending.length,0);
  assert.equal((await request('accounts')).find(account=>account.id===usd).exactBalance,'10.00');
  const usdSecond = (await request('accounts', 'POST',
    {name: 'Fictional USD second', type: 'BANK', currency: 'USD', initialBalance: '5.00'}, 201)).id;
  const corrected = (await request('transactions', 'POST', {
    type: 'EXPENSE', amount: '160.50', nativeAmount: '2.00', ledgerPerNative: '80.25',
    conversionDate: date, occurredAt: new Date().toISOString(), paymentSource: 'MANUAL',
    description: 'Fictional corrected foreign entry', sourceAccountId: usd, clientRequestId: randomUUID(),
  }, 201)).id;
  const foreignCorrection = {expectedRevision:(await request('transactions/'+corrected)).revision,
    accountId:usdSecond,nativeAmount:'3.00',amount:'240.75',ledgerPerNative:'80.25',
    conversionDate:date,clientOperationId:randomUUID()};
  await request('transactions/'+corrected+'/foreign-financial','PATCH',foreignCorrection,204);
  await request('transactions/'+corrected+'/foreign-financial','PATCH',foreignCorrection,204);
  await request('transactions/'+corrected+'/foreign-financial','PATCH',
    {...foreignCorrection,clientOperationId:randomUUID()},409);
  assert.equal((await request('transactions/'+corrected)).exactAmount,'240.75');
  assert.equal((await request('accounts')).find(account=>account.id===usd).exactBalance,'10.00');
  assert.equal((await request('accounts')).find(account=>account.id===usdSecond).exactBalance,'2.00');
  await offlineLedger.connect({sessionId:currentSession.id});
  const correctedRevision=(await request('transactions/'+corrected)).revision;
  await offlineLedger.enqueueMutation(ownerId,{kind:'trash',id:corrected,
    payload:{expectedRevision:correctedRevision,clientOperationId:randomUUID()}});
  assert.equal((await offlineLedger.read(ownerId)).pending[0].foreign.nativeAmount,'3.00');
  loseMutationReply=true;
  await assert.rejects(new OfflineLedger(offlineStorage,offlineApi,action=>action())
    .sync(ownerId,{sessionId:currentSession.id}),{status:0});
  assert.equal((await request('accounts')).find(account=>account.id===usdSecond).exactBalance,'5.00');
  await new OfflineLedger(offlineStorage,offlineApi,action=>action()).sync(ownerId,{sessionId:currentSession.id});
  const trashedForeign=(await request('transactions/trash')).find(row=>row.id===corrected);
  assert.equal(trashedForeign.sourceAccountId,usdSecond);
  assert.equal(trashedForeign.exactNativeAmount,'3.00');
  await offlineLedger.enqueueMutation(ownerId,{kind:'restore',id:corrected,
    payload:{expectedRevision:trashedForeign.revision,clientOperationId:randomUUID()}});
  await new OfflineLedger(offlineStorage,offlineApi,action=>action()).sync(ownerId,{sessionId:currentSession.id});
  assert.equal((await request('accounts')).find(account=>account.id===usdSecond).exactBalance,'2.00');
  const usdOffline=(await request('accounts','POST',
    {name:'Fictional USD offline correction',type:'BANK',currency:'USD',initialBalance:'10.00'},201)).id;
  const offlineEditable=(await request('transactions','POST',{
    type:'EXPENSE',amount:'160.50',nativeAmount:'2.00',ledgerPerNative:'80.25',
    conversionDate:date,occurredAt:new Date().toISOString(),paymentSource:'MANUAL',
    description:'Fictional offline correction',sourceAccountId:usdOffline,clientRequestId:randomUUID(),
  },201)).id;
  await offlineLedger.connect({sessionId:currentSession.id});
  const offlineEdit={kind:'foreign-edit',id:offlineEditable,payload:{
    expectedRevision:(await request('transactions/'+offlineEditable)).revision,
    clientOperationId:randomUUID(),accountId:usdOffline,nativeAmount:'3.00',amount:'240.75',
    ledgerPerNative:'80.25',conversionDate:date}};
  await offlineLedger.enqueueMutation(ownerId,offlineEdit);
  assert.equal((await offlineLedger.read(ownerId)).pending[0].foreign.nativeAmount,'2.00');
  loseMutationReply=true;
  await assert.rejects(new OfflineLedger(offlineStorage,offlineApi,action=>action())
    .sync(ownerId,{sessionId:currentSession.id}),{status:0});
  assert.equal((await request('accounts')).find(account=>account.id===usdOffline).exactBalance,'7.00');
  await new OfflineLedger(offlineStorage,offlineApi,action=>action()).sync(ownerId,{sessionId:currentSession.id});
  assert.equal((await request('transactions/'+offlineEditable)).exactAmount,'240.75');
  assert.equal((await request('accounts')).find(account=>account.id===usdOffline).exactBalance,'7.00');
  const foreignExpense = (await request('transactions', 'POST', {
    type: 'EXPENSE', amount: '1.00', nativeAmount: '3.00', ledgerPerNative: '0.333333333333',
    conversionDate: date, occurredAt: new Date().toISOString(), paymentSource: 'MANUAL',
    description: 'Fictional foreign purchase', sourceAccountId: usd, clientRequestId: randomUUID(),
  }, 201)).id;
  for (const reportingAmount of ['0.33', '0.34', '0.33']) {
    const body = {amount: reportingAmount, nativeAmount: '1.00',
      reason: 'Fictional receipt', clientRequestId: randomUUID()};
    const path = 'transactions/' + foreignExpense + '/refunds';
    await request(path, 'POST', body, 201);
    await request(path, 'POST', body, 201);
  }
  assert.equal((await request('accounts')).find(account => account.id === usd).exactBalance, '10.00');
  assert.equal((await request('transactions/' + foreignExpense + '/refunds')).length, 3);

  const group = (await request('groups', 'POST', {name: 'Fictional dinner'}, 201)).id;
  const friend = (await request('friends', 'POST', {name: 'Fictional roommate'}, 201)).id;
  const groupPath = 'groups/' + group;
  await request(groupPath + '/members', 'POST', {friendId: friend}, 201);
  const meal = (await request('transactions', 'POST', {
    type: 'EXPENSE', amount: '60.00', sourceAccountId: bank.id,
    description: 'Fictional shared meal', clientRequestId: randomUUID(),
  }, 201)).id;
  await request(groupPath + '/expenses', 'POST', {title: 'Fictional shared meal', amount: '60.00',
    sourceTransactionId: meal, splitMode: 'EQUAL', participants: [{friendId: null}, {friendId: friend}]}, 201);
  const repayment = async amount => (await request(groupPath + '/settlements', 'POST', {
    fromFriendId: friend, toFriendId: null, amount, clientRequestId: randomUUID(),
  }, 201)).id;
  const first = await repayment('10.00');
  const second = await repayment('15.00');
  const third = await repayment('5.00');
  const receipt = (await request('transactions', 'POST', {
    type: 'INCOME', amount: '25.00', destinationAccountId: bank.id,
    description: 'Fictional group receipt', clientRequestId: randomUUID(),
  }, 201)).id;
  const beforeAllocation = (await request('accounts')).find(account => account.id === bank.id).exactBalance;
  const allocationPath = groupPath + '/settlements/cash-allocation';
  const allocation = {transactionId: receipt, expectedRevision: 0, settlementIds: [first, second]};
  await request(allocationPath, 'POST', allocation);
  await request(allocationPath, 'POST', allocation);
  assert.equal((await request(groupPath + '/settlements/cash-allocation-totals'))[receipt], '25.00');
  assert.equal((await request('accounts')).find(account => account.id === bank.id).exactBalance, beforeAllocation);
  const mealCategory=(await request('categories','POST',{name:'Fictional meals',type:'EXPENSE'},201)).id;
  const monthKey=today.slice(0,7);
  await request('budgets','POST',{categoryId:mealCategory,limitAmount:'100.00',
    year:Number(monthKey.slice(0,4)),month:Number(monthKey.slice(5,7))},201);
  const mealBudget=async()=>(await request('budgets?year='+monthKey.slice(0,4)+'&month='+monthKey.slice(5,7)))
    .find(row=>row.categoryId===mealCategory);
  assert.equal((await mealBudget()).exactSpent,'0.00');
  const mealBefore=await request('transactions/'+meal);
  await request('transactions/'+meal+'/category','PATCH',
    {categoryId:mealCategory,expectedRevision:mealBefore.revision},204);
  await request('transactions/'+meal+'/category','PATCH',
    {categoryId:mealCategory,expectedRevision:mealBefore.revision},409);
  assert.equal((await request('transactions/'+meal)).categoryId,mealCategory);
  assert.equal((await mealBudget()).exactSpent,'60.00');
  const cashReport=async()=>await request('analytics/report?year='+monthKey.slice(0,4)+'&month='+monthKey.slice(5,7));
  const categorizedCash=(await cashReport()).reimbursements;
  assert.equal(categorizedCash.received,'25.00');
  assert.equal(categorizedCash.receivedByCategory.find(row=>row.name==='Fictional meals').amount,'25.00');
  assert.equal(categorizedCash.unallocatedReceived,'0.00');
  const linkedBefore=await request('transactions/'+meal);
  await request('transactions/'+meal,'PATCH',{expectedRevision:linkedBefore.revision,
    description:'Reviewed fictional shared meal',merchant:'Fictional merchant',note:'Reviewed details'},204);
  await request('transactions/'+meal,'PATCH',{expectedRevision:linkedBefore.revision,
    description:'Stale overwrite'},409);
  const linkedAfter=await request('transactions/'+meal);
  assert.equal(linkedAfter.description,'Reviewed fictional shared meal');
  assert.equal(linkedAfter.occurredAt,linkedBefore.occurredAt);
  assert.equal((await mealBudget()).exactSpent,'60.00');
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,beforeAllocation);
  await request(allocationPath, 'POST', {...allocation, settlementIds: [first, third]}, 409);
  assert.equal((await request(groupPath + '/settlements')).find(row => row.id === third).linkedTransactionId, null);
  await request(groupPath + '/settlements/' + first + '/cash-match', 'DELETE', undefined, 204);
  assert.equal((await request(groupPath + '/settlements/cash-allocation-totals'))[receipt], '15.00');
  assert.equal((await request('accounts')).find(account => account.id === bank.id).exactBalance, beforeAllocation);
  await request(groupPath+'/expenses','POST',{title:'Fictional second bill',amount:'10.00',
    splitMode:'EQUAL',participants:[{friendId:null},{friendId:friend}]},201);
  const uncertainCash=(await cashReport()).reimbursements;
  assert.equal(uncertainCash.received,'15.00');
  assert.deepEqual(uncertainCash.receivedByCategory,[]);
  assert.equal(uncertainCash.unallocatedReceived,'15.00');
  const upiDue=await repayment('5.00');
  const capture=await request('upi/captures','POST',{clientEventId:randomUUID(),direction:'CREDIT',
    amount:'5.00',counterparty:'Fictional roommate',sourcePackage:'fictional.upi',
    referenceId:'FIXTURE'+randomUUID().replaceAll('-','').slice(0,12).toUpperCase(),
    occurredAt:new Date(Date.now()-60000).toISOString()},201);
  const confirmed=await request('upi/review','POST',{captureId:capture.id,action:'CONFIRM',accountId:bank.id});
  const reviewed=(await request('upi/captures?status=CONFIRMED&size=100')).items;
  assert.ok(reviewed.some(row=>row.id===capture.id && row.linkedTransactionId===confirmed.linkedTransactionId));
  const beforeUpiMatch=(await request('accounts')).find(account=>account.id===bank.id).exactBalance;
  const matchPath=groupPath+'/settlements/'+upiDue+'/cash-match';
  const upiMatch={transactionId:confirmed.linkedTransactionId,expectedRevision:0};
  await request(matchPath,'POST',upiMatch);
  await request(matchPath,'POST',upiMatch);
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,beforeUpiMatch);
  await request(groupPath+'/settlements/'+third+'/cash-match','POST',upiMatch,409);
  await request(matchPath,'DELETE',undefined,204);
  assert.equal((await request('accounts')).find(account=>account.id===bank.id).exactBalance,beforeUpiMatch);
  await request('security/reauth','POST',{password});
  const passphrase='fictional local recovery passphrase';
  const encrypted=await request('privacy/backup','POST',{passphrase});
  const fileText=JSON.stringify(encrypted);
  const selectedBackup=await readPickedBackup({canceled:false,assets:[{
    name:'fictional-backup.json',mimeType:'application/json',size:fileText.length,
    file:{size:fileText.length,text:async()=>fileText},
  }]},{web:true});
  const backupPreview=await request('privacy/backup/preview','POST',{
    passphrase,backup:JSON.parse(selectedBackup.text),
  });
  assert.equal(backupPreview.sourceEmail,email);
  assert.equal(backupPreview.restoreAvailable,false,'Nonempty fictional account must not be overwritten');
  await request('auth/logout', 'POST', {}, 204);
  await request('accounts', 'GET', undefined, 401);
  console.log('Lesson 11 local fixture passed: email, onboarding, recurring and loan corrections, statement review, queued foreign expense and income, offline foreign correction and trash/restore replay, foreign refund, group allocation, UPI cash match and encrypted backup preview.');
}

main().catch(error => { console.error(error.message); process.exitCode = 1; });
