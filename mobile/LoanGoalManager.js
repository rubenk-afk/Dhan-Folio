import React,{useEffect,useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme,Button} from './ui';
import {request} from './api';
import {decimal} from './money';
import {randomUUID} from 'expo-crypto';
import {reversibleLoanEvents,cancellableOpening} from './loanReversals';
import {reviewOpeningCorrection} from './loanOpeningCorrection';

export default function LoanGoalManager({token,currency,hidden,run,busy,close}){
  const {s}=useTheme();
  const [accounts,setAccounts]=useState([]),[loans,setLoans]=useState(null),[goals,setGoals]=useState([]);
  const [draft,setDraft]=useState(null),[confirm,setConfirm]=useState(false),[events,setEvents]=useState(null);
  const [reversal,setReversal]=useState(null);
  const [openingCancel,setOpeningCancel]=useState(null);
  const [openingCorrection,setOpeningCorrection]=useState(null);
  const money=v=>hidden?'••••':currency+' '+v;
  async function load(){
    const [a,l,g]=await Promise.all([request('accounts',token),request('loans',token),request('goals',token)]);
    setAccounts(a.filter(x=>x.type!=='CREDIT_CARD'&&x.currency===currency));setLoans(l);setGoals(g);setDraft(null);setConfirm(false);setEvents(null);setReversal(null);setOpeningCancel(null);setOpeningCorrection(null);
  }
  useEffect(()=>{run(load);},[]);
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  function open(kind,item=null){
    setConfirm(false);setEvents(null);setReversal(null);setOpeningCancel(null);setOpeningCorrection(null);
    setDraft({kind,id:item?.id,requestId:randomUUID(),accountId:item?.accountId||item?.openingAccountId||accounts[0]?.id,
      direction:'LENT',party:'',name:item?.name||'',amount:kind==='goal'?item?.exactTarget||'':'',loan:item});
  }
  function edit(changes){setDraft({...draft,...changes});setConfirm(false);}
  async function save(){
    if(draft.kind==='goal'){
      const target=decimal(draft.amount);if(!target)throw Error('Enter a positive goal target with up to two decimals.');
      if(!draft.name.trim())throw Error('Enter a goal name.');
      await request(draft.id?'goals/'+draft.id:'goals',token,
        {accountId:draft.accountId,name:draft.name.trim(),target},draft.id?'PATCH':'POST');
    }else{
      const amount=decimal(draft.amount);if(!amount)throw Error('Enter a positive amount with up to two decimals.');
      if(draft.kind==='open'){
        if(!draft.party.trim())throw Error('Enter the person or lender.');
        await request('loans',token,{requestId:draft.requestId,accountId:draft.accountId,
          direction:draft.direction,party:draft.party.trim(),amount},'POST');
      }else await request('loans/'+draft.id+'/'+(draft.kind==='interest'?'interest':'repay'),token,
        {requestId:draft.requestId,accountId:draft.accountId,amount},'POST');
    }
    await load();
  }
  const field=(label,value,onChange,max=120)=><><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label}
    style={s.input} value={value} maxLength={max} onChangeText={onChange} editable={!busy}/></>;
  return <View>{action('Back to Insights',close)}
    <Text style={s.heading}>Loans and savings goals</Text>
    <Text style={s.muted}>Record principal and interest actually paid or received. The app does not send money, calculate interest due or convert currencies.</Text>
    {draft ? <>
      <Text style={s.section}>{draft.kind==='open'?'Record lending or borrowing':draft.kind==='repay'?'Record principal repayment':draft.kind==='interest'?'Record interest paid or received':draft.id?'Edit savings goal':'Create savings goal'}</Text>
      {draft.kind==='open'&&<>
        {action((draft.direction==='LENT'?'✓ ':'')+'I lent money',()=>edit({direction:'LENT'}))}
        {action((draft.direction==='BORROWED'?'✓ ':'')+'I borrowed money',()=>edit({direction:'BORROWED'}))}
        {field('Person or lender',draft.party,v=>edit({party:v}))}
      </>}
      {draft.kind==='goal'&&field('Goal name',draft.name,v=>edit({name:v}))}
      <Text style={s.field}>Account</Text>
      {accounts.map(a=><View key={a.id}>{action((a.id===draft.accountId?'✓ ':'')+a.name,
        ()=>edit({accountId:a.id}),draft.kind==='goal'&&!!draft.id&&a.id!==draft.accountId)}</View>)}
      {field((draft.kind==='goal'?'Target':'Amount')+' · '+currency,draft.amount,v=>edit({amount:v}),20)}
      {draft.kind!=='goal'&&<Text style={s.muted}>{draft.kind==='open'?
        (draft.direction==='LENT'?'Lending subtracts from the chosen account and creates a receivable.':'Borrowing adds to the chosen account and creates a debt.'):
        (draft.kind==='interest'?'Record only interest that actually moved through this account. Principal owed stays the same. ': '')+
        (draft.loan.direction==='LENT'?'This adds to the chosen account.':'This subtracts from the chosen account.')}</Text>}
      {action(confirm?'Confirm ledger entry':'Review '+(draft.kind==='goal'?'goal':'balance movement'),
        ()=>confirm?run(save):setConfirm(true),!draft.accountId)}
      {action('Cancel',()=>setDraft(null))}
    </> : <>
      <Text style={s.section}>Loans</Text>
      {action('Record lending or borrowing',()=>open('open'),!accounts.length)}
      {loans?.length===0&&<Text style={s.muted}>No loan records yet.</Text>}
      {loans?.map(l=><View key={l.id} style={s.item}><Text style={s.title}>{l.party} · {l.direction==='LENT'?'Lent':'Borrowed'}{l.cancelled?' · Cancelled opening':''}</Text>
        <Text style={s.muted}>Principal {money(l.exactPrincipal)} · Outstanding {money(l.exactOutstanding)}</Text>
        {action('View entries',()=>run(async()=>{setOpeningCancel(null);setOpeningCorrection(null);setEvents({id:l.id,loan:l,rows:await request('loans/'+l.id+'/events',token)});} ))}
        {!l.cancelled&&l.exactOutstanding!=='0.00'&&action('Record principal repayment',()=>open('repay',l))}
        {!l.cancelled&&action(l.direction==='LENT'?'Record interest received':'Record interest paid',()=>open('interest',l))}</View>)}
      {events&&<View style={s.item}><Text style={s.title}>Loan #{events.id} entries</Text>
        {events.rows.map(e=><View key={e.id} style={s.item}>
          <Text style={s.muted}>{e.kind} · {money(e.exactAmount)} · account #{e.accountId}
            {e.reversesEventId?' · reverses #'+e.reversesEventId:''}</Text>
          {reversibleLoanEvents(events.rows).some(candidate=>candidate.id===e.id) && !reversal &&
            action('Review reversal of entry #'+e.id,()=>setReversal({event:e,requestId:randomUUID(),confirmed:false}))}
        </View>)}
        {!events.loan.cancelled && cancellableOpening(events.rows) && hidden &&
          <Text style={s.muted}>Show balances in Profile before reviewing an opening correction.</Text>}
        {!events.loan.cancelled && cancellableOpening(events.rows) && !openingCancel && !hidden &&
          action('Review cancellation of opening entry',()=>setOpeningCancel({requestId:randomUUID(),confirmed:false}))}
        {openingCancel&&<View style={s.item}>
          <Text style={s.title}>Cancel opening for {events.loan.party}</Text>
          <Text style={s.muted}>{events.loan.direction==='LENT'?'Return':'Remove'} {money(events.loan.exactPrincipal)} {events.loan.direction==='LENT'?'to':'from'} {accounts.find(a=>a.id===events.loan.openingAccountId)?.name||'account #'+events.loan.openingAccountId} now. Outstanding principal becomes zero. This is allowed only before any repayment or interest entry exists. The opening and correction remain in history. No bank payment is made.</Text>
          {action(openingCancel.confirmed?'Confirm opening cancellation':'I reviewed the account movement',()=>openingCancel.confirmed?
            run(async()=>{await request('loans/'+events.id+'/cancel-opening',token,
              {requestId:openingCancel.requestId},'POST');await load();}):setOpeningCancel({...openingCancel,confirmed:true}),hidden)}
          {action('Keep loan',()=>setOpeningCancel(null))}
        </View>}
        {!events.loan.cancelled && !openingCorrection && !hidden &&
          action('Review opening amount correction',()=>setOpeningCorrection({value:events.loan.exactPrincipal,
            requestId:randomUUID(),quote:null}))}
        {openingCorrection&&<View style={s.item}>
          <Text style={s.title}>Correct opening principal · {events.loan.party}</Text>
          <Text style={s.muted}>The original opening and all repayments and interest remain in history. A correction posts one difference to the opening account now; the server also checks past repayments. No bank payment is made.</Text>
          {field('Corrected principal · '+currency,openingCorrection.value,
            value=>setOpeningCorrection({...openingCorrection,value,quote:null,requestId:randomUUID()}),20)}
          {openingCorrection.quote&&<Text style={s.muted}>Principal {money(openingCorrection.quote.expectedPrincipal)} → {money(openingCorrection.quote.newPrincipal)}. Outstanding {money(openingCorrection.quote.oldOutstanding)} → {money(openingCorrection.quote.correctedOutstanding)}. {accounts.find(a=>a.id===events.loan.openingAccountId)?.name||'Opening account'} changes {currency} {openingCorrection.quote.accountDelta} now.</Text>}
          {action(openingCorrection.quote?'Confirm opening correction':'Review principal and cash movement',()=>
            openingCorrection.quote?run(async()=>{await request('loans/'+events.id+'/correct-opening',token,
              {requestId:openingCorrection.requestId,expectedPrincipal:openingCorrection.quote.expectedPrincipal,
                expectedLastEventId:events.rows.at(-1)?.id,newPrincipal:openingCorrection.quote.newPrincipal},'POST');await load();}):
              run(()=>setOpeningCorrection({...openingCorrection,quote:reviewOpeningCorrection(events.loan,
                openingCorrection.value,accounts.find(a=>a.id===events.loan.openingAccountId))})),hidden)}
          {action('Keep current principal',()=>setOpeningCorrection(null))}
        </View>}
        {reversal&&<View style={s.item}>
          <Text style={s.title}>Reverse {reversal.event.kind.toLowerCase()} entry #{reversal.event.id}</Text>
          <Text style={s.muted}>{money(reversal.event.exactAmount)} · {accounts.find(a=>a.id===reversal.event.accountId)?.name||'Account #'+reversal.event.accountId}. This records an opposite cash movement now, even for an older entry. Repayment reversal restores principal owed; interest reversal leaves principal unchanged. The original entry stays in history. No bank payment is made.</Text>
          {action(reversal.confirmed?'Confirm reversal':'Review and confirm reversal',()=>reversal.confirmed?
            run(async()=>{await request('loans/'+events.id+'/events/'+reversal.event.id+'/reverse',token,
              {requestId:reversal.requestId},'POST');await load();}):setReversal({...reversal,confirmed:true}))}
          {action('Cancel reversal',()=>setReversal(null))}
        </View>}
      </View>}
      <Text style={s.section}>Savings goals</Text>
      <Text style={s.muted}>One goal per account. Progress reads that account’s current balance; it never transfers or reserves money.</Text>
      {action('Create goal',()=>open('goal'),!accounts.length)}
      {goals.map(g=><View key={g.id} style={s.item}><Text style={s.title}>{g.name}{g.archived?' · archived':''}</Text>
        <Text style={s.muted}>{g.accountName} · {money(g.exactProgress)} of {money(g.exactTarget)}</Text>
        {!g.archived&&action('Edit goal',()=>open('goal',g))}
        {action(g.archived?'Restore goal':'Archive goal',()=>run(async()=>{
          await request('goals/'+g.id+'/'+(g.archived?'restore':'archive'),token,{},'POST');await load();
        }))}</View>)}
    </>}
  </View>;
}
