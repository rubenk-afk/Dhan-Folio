import React,{useState,useEffect} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {randomUUID} from 'expo-crypto';
import {Button,s,} from './ui';
import {decimal} from './money';
import {cashCandidates} from './reimbursementCash';
import {allocationCandidates,cents,formatted} from './groupCashAllocation';
import {request} from './api';

const owner={id:null,name:'You'};
const modes={EQUAL:'Equal',EXACT:'Exact amounts',PERCENTAGE:'Percentages',CUSTOM:'Weights'};
function Field({label,value,change,numeric=false,max=120}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label} style={s.input} value={value}
    keyboardType={numeric?'decimal-pad':'default'} maxLength={max} onChangeText={change}/></>;
}
export default function GroupBook({token,currency,hidden,run,busy,close,backLabel='Back to dashboard'}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [groups,setGroups]=useState([]);
  const [friends,setFriends]=useState([]);
  const [book,setBook]=useState(null);
  const [form,setForm]=useState(null);
  const [name,setName]=useState('');
  const [note,setNote]=useState('');
  const call=(path,data,method)=>request(path,token,data,method);
  const money=v=>hidden?'••••':currency+' '+v;
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  function edit(patch){setForm({...form,...patch});}
  async function home(){
    const list=await call('groups');setGroups(list);setBook(null);setForm(null);setName('');
  }
  async function open(group){
    const path='groups/'+group.id;
    const [members,expenses,settlements,balance,contacts]=await Promise.all([
      call(path+'/members'),call(path+'/expenses'),call(path+'/settlements'),call(path+'/balances'),call('friends')]);
    setFriends(contacts);setBook({group,path,members,expenses,settlements,balance});setForm(null);setName('');
  }
  useEffect(()=>{run(home);},[]);
  const people=[owner,...(book?.members || []).map(m=>({id:m.friendId,name:m.friendName}))];
  function startBill(){
    run(async()=>{
      const [transactions,categories]=await Promise.all([call('transactions'),call('categories')]);
      setForm({kind:'bill',title:'',amount:'',payer:null,mode:'EQUAL',ids:people.map(p=>p.id),values:{},source:null,
        category:null,categories:categories.filter(c=>c.type==='EXPENSE' && !c.archived),
        purchases:transactions.filter(t=>t.type==='EXPENSE')});
    });
  }
  async function saveBill(){
    const amount=decimal(form.amount);
    if(!amount || !form.title.trim() || !form.ids.length) throw Error('Enter a title, a positive total and at least one participant.');
    const participants=people.filter(p=>form.ids.includes(p.id)).map(p=>{
      const value=form.values[p.id] || '';
      if(form.mode==='EXACT'){
        const share=decimal(value);
        if(!share) throw Error('Enter a positive amount for every selected person.');
        return {friendId:p.id,amount:share};
      }
      if(['CUSTOM','PERCENTAGE'].includes(form.mode)){
        if(!/^\d{1,9}(\.\d{1,4})?$/.test(value) || Number(value)<=0) throw Error('Enter a positive portion with up to four decimal places.');
        return {friendId:p.id,portion:value};
      }
      return {friendId:p.id};
    });
    try{
      await call(book.path+'/expenses',{title:form.title.trim(),amount,paidByFriendId:form.payer,sourceTransactionId:form.source,
        categoryId:form.source?null:form.category,splitMode:form.mode,participants});
    }catch(e){
      if(e.status===0 || e.status>=500){setForm(null);throw Error('Bill save unconfirmed. Refresh group history before entering it again.');}
      if(e.status===400) throw Error('Check the split. Exact amounts must equal the bill, percentages must total 100, and each share must be at least 0.01.');
      throw e;
    }
    setForm(null);await open(book.group);
  }
  async function saveSettlement(){
    const amount=decimal(form.amount);
    if(!amount) throw Error('Enter a positive repayment.');
    const idFor=key=>book.balance.balances.find(p=>p.participantKey===key).friendId;
    await call(book.path+'/settlements',{clientRequestId:form.key,fromFriendId:idFor(form.payment.fromParticipantKey),
      toFriendId:idFor(form.payment.toParticipantKey),amount});
    setForm(null);await open(book.group);
  }
  async function startCashMatch(payment){
    if(hidden) throw Error('Show amounts on the dashboard before reviewing a cash match.');
    const [entries,accounts]=await Promise.all([call('transactions'),call('accounts')]);
    const captures=[];
    for(let page=0;page<20;page++){
      const result=await call('upi/captures?status=CONFIRMED&size=100&page='+page);
      captures.push(...result.items);
      if(!result.hasNext)break;
      if(page===19)throw Error('Too many UPI reviews to check safely. Contact support before matching.');
    }
    setForm({kind:'cashMatch',payment,selected:null,reviewed:false,accounts,
      entries:cashCandidates(entries,accounts,payment,currency,false,
        book.settlements.map(s=>s.linkedTransactionId).filter(Boolean),captures)});
  }
  async function startPartialCashMatch(payment){
    if(hidden) throw Error('Show amounts on the dashboard before reviewing a cash match.');
    const [entries,accounts]=await Promise.all([call('transactions'),call('accounts')]);
    setForm({kind:'partialCashMatch',payment,selected:null,reviewed:false,key:randomUUID(),accounts,
      entries:cashCandidates(entries,accounts,payment,currency,true,
        book.settlements.map(s=>s.linkedTransactionId).filter(Boolean))});
  }
  async function startAllocation(){
    if(hidden)throw Error('Show amounts before allocating a cash entry.');
    const [entries,accounts,totals]=await Promise.all([call('transactions'),call('accounts'),
      call(book.path+'/settlements/cash-allocation-totals')]);
    const candidates=allocationCandidates(entries,accounts,totals,currency);
    setForm({kind:'allocation',entries:candidates,selected:null,settlementIds:[],reviewed:false});
  }
  async function saveAllocation(){
    const entry=form.entries.find(t=>t.id===form.selected);
    const selected=book.settlements.filter(s=>form.settlementIds.includes(s.id));
    if(!entry || !form.reviewed || selected.length<2)throw Error('Review one cash entry and at least two repayments.');
    await call(book.path+'/settlements/cash-allocation',{
      transactionId:entry.id,expectedRevision:entry.revision,settlementIds:selected.map(s=>s.id)});
    await open(book.group);
  }
  async function saveCashMatch(){
    const entry=form.entries.find(t=>t.id===form.selected);
    if(!entry || !form.reviewed)throw Error('Review and confirm the exact cash entry first.');
    await call(book.path+'/settlements/'+form.payment.id+'/cash-match',
      {transactionId:entry.id,expectedRevision:entry.revision});
    await open(book.group);
  }
  async function savePartialCashMatch(){
    const entry=form.entries.find(t=>t.id===form.selected);
    if(!entry || !form.reviewed)throw Error('Review and confirm the cash entry first.');
    const friendFor=key=>{
      const person=book.balance.balances.find(p=>p.participantKey===key);
      if(!person)throw Error('Group balances changed. Refresh before recording this repayment.');
      return person.friendId;
    };
    await call(book.path+'/settlements/from-cash-entry',{
      settlement:{clientRequestId:form.key,fromFriendId:friendFor(form.payment.fromParticipantKey),
        toFriendId:friendFor(form.payment.toParticipantKey),amount:entry.exactAmount},
      cashEntry:{transactionId:entry.id,expectedRevision:entry.revision}
    });
    await open(book.group);
  }
  async function changeName(path){
    if(!name.trim()) throw Error('Enter a name.');
    const result=await call(path,{name:name.trim()});setName('');
    if(path==='groups') await open(result);
    else {setFriends(await call('friends'));setNote('Friend saved. Choose Add below to include them in this group.');}
  }
  if(!book) return <View>{action(backLabel,close)}<Text style={s.heading}>Shared expenses</Text>
    <Field label="New group name" value={name} change={setName}/>{action('Create group',()=>run(()=>changeName('groups')))}
    {action('Refresh groups',()=>run(home))}
    {groups.map(g=><View key={g.id}>{action(g.name,()=>run(()=>open(g)))}</View>)}</View>;
  if(form?.kind==='bill') return <View>{action('Back to group',()=>setForm(null))}
    <Text style={s.heading}>Split a bill</Text><Field label="Bill title" value={form.title} change={title=>edit({title})}/>
    <Field label={'Total · '+currency} value={form.amount} change={amount=>edit({amount,source:null})} numeric max={20}/>
    <Text style={s.field}>Who paid?</Text>{people.map(p=><View key={'payer'+p.id}>{action((form.payer===p.id?'✓ ':'')+p.name,()=>edit({payer:p.id,source:null}))}</View>)}
    {form.payer===null && <><Text style={s.field}>Link an existing personal expense (optional)</Text>
      {form.source!==null && action('Remove link',()=>edit({source:null}))}
      {form.purchases.filter(t=>t.exactAmount===decimal(form.amount)).map(t=><View key={t.id}>{action((form.source===t.id?'✓ ':'')+t.description+' · #'+t.id,()=>edit({source:t.id}))}</View>)}</>}
    <Text style={s.field}>Expense category</Text>
    {form.source!==null?<Text style={s.muted}>Uses the linked transaction's category for budgets.</Text>:<>
      {action((form.category===null?'✓ ':'')+'No category',()=>edit({category:null}))}
      {form.categories.map(c=><View key={c.id}>{action((form.category===c.id?'✓ ':'')+c.name,()=>edit({category:c.id}))}</View>)}
    </>}
    <Text style={s.field}>Split method</Text>{Object.entries(modes).map(([id,label])=><View key={id}>{action((id===form.mode?'✓ ':'')+label,()=>edit({mode:id}))}</View>)}
    <Text style={s.field}>Who shares this bill?</Text>{people.map(p=>{
      const included=form.ids.includes(p.id);
      return <View key={'share'+p.id}>{action((included?'✓ ':'')+p.name,()=>edit({ids:included?form.ids.filter(i=>i!==p.id):[...form.ids,p.id]}))}
        {included && form.mode!=='EQUAL' && <Field label={p.name+' · '+modes[form.mode]} value={form.values[p.id] || ''} numeric
          change={v=>edit({values:{...form.values,[p.id]:v}})}/>}</View>;
    })}{action('Save bill',()=>run(saveBill))}</View>;
  if(form?.kind==='settle') return <View>{action('Back to group',()=>setForm(null))}
    <Text style={s.heading}>Record repayment</Text><Text style={s.title}>{form.payment.fromName} → {form.payment.toName}</Text>
    <Field label={'Amount repaid · '+currency} value={form.amount} change={amount=>edit({amount,key:randomUUID()})} numeric max={20}/>
    <Text style={s.muted}>Record the amount already paid. This updates the group balance.</Text>
    {action('Confirm repayment',()=>run(saveSettlement))}</View>;
  if(form?.kind==='cashMatch') {
    const chosen=form.entries.find(t=>t.id===form.selected);
    return <View>{action('Back to group',()=>setForm(null))}
      <Text style={s.heading}>Match repayment to cash</Text>
      <Text style={s.muted}>Choose an uncategorized manual entry or a confirmed UPI review after checking your account. A UPI review is an observation, not proof the bank settled it. Matching will not change the balance or send money.</Text>
      <Text style={s.title}>{form.payment.fromName} → {form.payment.toName} · {money(form.payment.exactAmount)}</Text>
      {!form.entries.length && <Text style={s.muted}>No matching uncategorized entry. Record a manual entry in Activity or confirm a UPI review in Pay, then return here.</Text>}
      {form.entries.map(t=><View key={t.id} style={s.item}>{action((form.selected===t.id?'✓ ':'')+
        (t.description||t.type)+' · #'+t.id+' · '+money(t.exactAmount)+' · '+t.paymentSource,()=>edit({selected:t.id,reviewed:false}))}
        <Text style={s.muted}>{t.type} · {new Date(t.occurredAt).toLocaleDateString('en-IN')} · {form.accounts.find(a=>a.id===(t.sourceAccountId||t.destinationAccountId))?.name||'Account unavailable'}</Text></View>)}
      {chosen && <><Text style={s.muted}>Review: {chosen.type} {money(chosen.exactAmount)} on {new Date(chosen.occurredAt).toLocaleDateString('en-IN')}. {chosen.upiReview?'UPI observation: '+chosen.upiReview.direction+' '+money(chosen.upiReview.exactAmount)+', reference '+(chosen.upiReview.referenceId||'not supplied')+'. Check any corrected amount or direction against the account. ':''}The cash entry may be in a different month than the group repayment.</Text>
        {action(form.reviewed?'✓ I checked this cash entry':'I checked this cash entry',()=>edit({reviewed:!form.reviewed}))}
        {action('Confirm match',()=>run(saveCashMatch),!form.reviewed)}</>}
    </View>;
  }
  if(form?.kind==='partialCashMatch') {
    const chosen=form.entries.find(t=>t.id===form.selected);
    return <View>{action('Back to group',()=>setForm(null))}
      <Text style={s.heading}>Record a partial cash repayment</Text>
      <Text style={s.title}>{form.payment.fromName} → {form.payment.toName} · up to {money(form.payment.exactAmount)}</Text>
      <Text style={s.muted}>Select one uncategorized manual entry for money already received or paid. Its exact amount becomes the partial group repayment. Confirming links that entry without another account movement; it does not send money.</Text>
      {!form.entries.length && <Text style={s.muted}>No eligible cash entry. Record one in Activity, then refresh this group.</Text>}
      {form.entries.map(t=><View key={t.id} style={s.item}>{action((form.selected===t.id?'✓ ':'')+
        (t.description||t.type)+' · #'+t.id+' · '+money(t.exactAmount),()=>edit({selected:t.id,reviewed:false,key:randomUUID()}))}
        <Text style={s.muted}>{t.type} · {new Date(t.occurredAt).toLocaleDateString('en-IN')} · {form.accounts.find(a=>a.id===(t.sourceAccountId||t.destinationAccountId))?.name||'Account unavailable'}</Text></View>)}
      {chosen && <><Text style={s.muted}>Review: {chosen.type} {money(chosen.exactAmount)} {chosen.type==='INCOME'?'from':'to'} {chosen.type==='INCOME'?form.payment.fromName:form.payment.toName}. The group repayment and cash link save together. A cash entry in another month stays in its original cash-flow month.</Text>
        {action(form.reviewed?'✓ I checked this cash entry':'I checked this cash entry',()=>edit({reviewed:!form.reviewed}))}
        {action('Confirm partial repayment and cash match',()=>run(savePartialCashMatch),!form.reviewed)}</>}
    </View>;
  }
  if(form?.kind==='allocation') {
    const chosen=form.entries.find(t=>t.id===form.selected);
    const selected=book.settlements.filter(r=>form.settlementIds.includes(r.id));
    const total=selected.reduce((sum,r)=>sum+cents(r.exactAmount),0n);
    const eligible=book.settlements.filter(r=>!r.linkedTransactionId &&
      (chosen?.type==='INCOME'?r.toFriendId===null && r.fromFriendId!==null:
        chosen?.type==='EXPENSE'?r.fromFriendId===null && r.toFriendId!==null:false));
    return <View>{action('Back to group',()=>setForm(null))}
      <Text style={s.heading}>Allocate one cash entry</Text>
      <Text style={s.muted}>Select money already recorded in Activity, then choose at least two group repayments. This only classifies that cash; it does not change your account balance or send money. Cash and repayment dates may differ.</Text>
      <Text style={s.section}>Group debt after recorded repayments</Text>
      {book.balance.suggestedPayments.length?book.balance.suggestedPayments.map(p=><Text key={p.fromParticipantKey+'|'+p.toParticipantKey} style={s.muted}>
        {p.fromName} → {p.toName} · {money(p.exactAmount)} still owed
      </Text>):<Text style={s.muted}>No group debt remains.</Text>}
      {!form.entries.length && <Text style={s.muted}>No eligible ledger-currency manual cash entries. Record one in Activity first.</Text>}
      {form.entries.map(t=><View key={t.id} style={s.item}>
        {action((form.selected===t.id?'✓ ':'')+(t.description||t.type)+' · #'+t.id+' · '+money(t.exactAmount),
          ()=>edit({selected:t.id,settlementIds:[],reviewed:false}))}
        <Text style={s.muted}>Already allocated {money(t.allocated)} · available {money(t.remaining)} · {t.type}</Text>
      </View>)}
      {chosen && <><Text style={s.section}>Repayments to allocate</Text>
        {!eligible.length && <Text style={s.muted}>No unmatched repayments in this group match this cash direction.</Text>}
        {eligible.map(r=><View key={r.id} style={s.item}>{action((form.settlementIds.includes(r.id)?'✓ ':'')+
          r.fromName+' → '+r.toName+' · '+money(r.exactAmount),()=>edit({settlementIds:form.settlementIds.includes(r.id)?
            form.settlementIds.filter(id=>id!==r.id):[...form.settlementIds,r.id],reviewed:false}))}</View>)}
        <Text style={s.title}>Selected {money(formatted(total))} · remaining after allocation {money(formatted(chosen.remainingCents>total?chosen.remainingCents-total:0n))}</Text>
        {total>chosen.remainingCents && <Text style={s.muted}>Selected repayments exceed the available cash amount.</Text>}
        {selected.length>=2 && total<=chosen.remainingCents && <>
          {action(form.reviewed?'✓ I checked the cash and repayments':'I checked the cash and repayments',()=>edit({reviewed:!form.reviewed}))}
          {action('Confirm allocation without another cash movement',()=>run(saveAllocation),!form.reviewed)}
        </>}</>}
    </View>;
  }
  return <View>{action('All groups',()=>run(home))}<Text style={s.heading}>{book.group.name}</Text>
    {action('Refresh group',()=>run(()=>open(book.group)))}
    <Text style={s.section}>Members</Text><Text style={s.title}>{people.map(p=>p.name).join(' · ')}</Text>
    <Field label="New friend name" value={name} change={setName}/>
    {action('Create friend',()=>run(()=>changeName('friends')))}
    {!!note && <Text style={s.muted}>{note}</Text>}
    {friends.filter(f=>!people.some(p=>p.id===f.id)).map(f=><View key={f.id}>{action('Add '+f.name,()=>run(async()=>{
      await call(book.path+'/members',{friendId:f.id});setNote('');await open(book.group);
    }))}</View>)}
    {action('Split a bill',startBill)}
    <Text style={s.section}>Balances</Text><Text style={s.muted}>Positive means owed to the person. Negative means they owe the group.</Text>
    {book.balance.balances.map(b=><Text key={b.participantKey} style={s.title}>{b.name} · {money(b.exactNet)}</Text>)}
    {!book.balance.suggestedPayments.length && <Text style={s.muted}>No repayments outstanding.</Text>}
    {book.balance.suggestedPayments.map(p=><View key={p.fromParticipantKey+p.toParticipantKey}>
      {action('Record '+p.fromName+' → '+p.toName+' · '+money(p.exactAmount),()=>setForm({kind:'settle',payment:p,amount:p.exactAmount,key:randomUUID()}))}
      {hidden?<Text style={s.muted}>Show amounts to review a cash match.</Text>:
        action('Record from an existing partial cash entry',()=>run(()=>startPartialCashMatch(p)))}
    </View>)}
    <Text style={s.section}>Bills</Text>{book.expenses.map(e=><View key={e.id} style={s.item}>
      <Text style={s.title}>{e.title} · {money(e.exactAmount)}{e.voided?' · Voided':''}</Text>
      <Text style={s.muted}>Paid by {e.paidByName} · {modes[e.splitMode]}{e.sourceTransactionId?' · Linked expense #'+e.sourceTransactionId:''}</Text>
      {e.splits.map(p=><Text key={p.id}>{p.participantName} · {money(p.exactAmount)}</Text>)}
      {!e.voided && action(form?.voidBill===e.id?'Confirm void bill':'Void bill',()=>form?.voidBill===e.id?run(async()=>{
        await call(book.path+'/expenses/'+e.id,null,'DELETE');await open(book.group);
      }):setForm({voidBill:e.id}))}</View>)}
    <Text style={s.section}>Repayments</Text>
    {book.settlements.filter(r=>!r.linkedTransactionId && (r.fromFriendId===null || r.toFriendId===null)).length>=2 &&
      action('Allocate one cash entry across repayments',()=>run(startAllocation),hidden)}
    {book.settlements.map(r=><View key={r.id} style={s.item}>
      <Text>{r.fromName} → {r.toName} · {money(r.exactAmount)}</Text>
      {r.linkedTransactionId?<>
        <Text style={s.muted}>Matched to cash entry #{r.linkedTransactionId}. The account balance was not changed by matching.</Text>
        {action(form?.unlinkPayment===r.id?'Confirm unlink cash entry':'Unlink cash entry',()=>form?.unlinkPayment===r.id?run(async()=>{
          await call(book.path+'/settlements/'+r.id+'/cash-match',null,'DELETE');await open(book.group);
        }):setForm({unlinkPayment:r.id}))}
      </>:<>
        {(r.fromFriendId===null || r.toFriendId===null) && <>
          {hidden && <Text style={s.muted}>Show amounts on the dashboard to review a cash match.</Text>}
          {action('Match existing cash entry',()=>run(()=>startCashMatch(r)),hidden)}
        </>}
        {action(form?.voidPayment===r.id?'Confirm void repayment':'Void repayment',()=>form?.voidPayment===r.id?run(async()=>{
        await call(book.path+'/settlements/'+r.id,null,'DELETE');await open(book.group);
        }):setForm({voidPayment:r.id}))}</>}
      </View>)}
  </View>;
}
