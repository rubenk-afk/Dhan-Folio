import React,{useState,useEffect} from 'react';
import {View, Switch} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {randomUUID} from 'expo-crypto';
import {Button,s,row,} from './ui';
import {decimal} from './money';
import {request} from './api';
import * as reminders from './reminders';

const today=()=>{
  const parts=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());
  const part=name=>parts.find(p=>p.type===name).value;
  return part('year')+'-'+part('month')+'-'+part('day');
};
export default function RecurringPlans({token,currency,hidden,run,busy,close,owner,onUpdate}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [plans,setPlans]=useState(null),[draft,setDraft]=useState(null);
  const [accounts,setAccounts]=useState([]),[categories,setCategories]=useState([]);
  const [history,setHistory]=useState(null),[notice,setNotice]=useState('');
  const call=(path,data,method)=>request(path,token,data,method);
  const action=(label,go)=><Button label={label} style={s.link} disabled={busy} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  const edit=patch=>setDraft({...draft,...patch,reviewed:false});
  async function load() {
    const list=await call('recurring');setPlans(list);onUpdate(list);
    await reminders.refresh(owner,list);
  }
  useEffect(()=>{run(load);},[]);
  async function begin() {
    const [a,c]=await Promise.all([call('accounts'),call('categories')]);
    const usable=a.filter(account=>!account.archived&&account.type!=='CREDIT_CARD'&&account.currency===currency);
    setAccounts(usable);setCategories(c.filter(category=>!category.archived));setHistory(null);
    setDraft({clientRequestId:randomUUID(),title:'',amount:'',type:'EXPENSE',sourceAccountId:usable[0]?.id,
      destinationAccountId:null,categoryId:null,firstDate:today(),frequency:'MONTHLY',reminderDays:0,autoPost:false});
  }
  async function beginEdit(plan) {
    const [a,c]=await Promise.all([call('accounts'),call('categories')]);
    setAccounts(a.filter(account=>!account.archived&&account.type!=='CREDIT_CARD'&&account.currency===currency));
    setCategories(c.filter(category=>!category.archived));setHistory(null);
    setDraft({id:plan.id,expectedRevision:plan.revision,title:plan.title,amount:plan.amount,type:plan.type,
      sourceAccountId:plan.sourceAccountId,destinationAccountId:plan.destinationAccountId,
      categoryId:plan.categoryId,firstDate:plan.firstDate,frequency:plan.frequency,
      reminderDays:plan.reminderDays,autoPost:plan.autoPost,reviewed:false});
  }
  async function beginSuccessor(plan) {
    const [a,c]=await Promise.all([call('accounts'),call('categories')]);
    setAccounts(a.filter(account=>!account.archived&&account.type!=='CREDIT_CARD'&&account.currency===currency));
    setCategories(c.filter(category=>!category.archived));setHistory(null);
    setDraft({clientRequestId:randomUUID(),replacesPlanId:plan.id,expectedRevision:plan.revision,
      predecessorTitle:plan.title,earliestDate:plan.nextDate,title:plan.title,amount:plan.amount,type:plan.type,
      sourceAccountId:plan.sourceAccountId,destinationAccountId:plan.destinationAccountId,
      categoryId:plan.categoryId,firstDate:plan.nextDate>today()?plan.nextDate:today(),
      frequency:plan.frequency,reminderDays:plan.reminderDays,autoPost:plan.autoPost,reviewed:false});
  }
  async function save() {
    const amount=decimal(draft.amount);
    if(!draft.title.trim() || !amount || !/^\d{4}-\d{2}-\d{2}$/.test(draft.firstDate))
      throw Error('Enter a name, positive amount and date as YYYY-MM-DD.');
    if(draft.replacesPlanId){
      if(!draft.reviewed)throw Error('Review the successor before saving.');
      const {clientRequestId,title,type,amount:raw,sourceAccountId,destinationAccountId,categoryId,
        firstDate,frequency,reminderDays,autoPost}=draft;
      await call('recurring/'+draft.replacesPlanId+'/successor',{expectedRevision:draft.expectedRevision,
        plan:{clientRequestId,title:title.trim(),type,amount,sourceAccountId,destinationAccountId,
          categoryId,firstDate,frequency,reminderDays,autoPost}});
    }else if(draft.id){
      if(!draft.reviewed)throw Error('Review the changed plan before saving.');
      await call('recurring/'+draft.id,{expectedRevision:draft.expectedRevision,title:draft.title.trim(),
        type:draft.type,amount,sourceAccountId:draft.sourceAccountId,
        destinationAccountId:draft.destinationAccountId,categoryId:draft.categoryId,
        firstDate:draft.firstDate,frequency:draft.frequency,reminderDays:draft.reminderDays,
        autoPost:draft.autoPost},'PUT');
    }else await call('recurring',{...draft,title:draft.title.trim(),amount});
    setDraft(null);await load();
  }
  function field(label,value,change,numeric=false) {
    return <><Text style={s.field}>{label}</Text><TextInput style={s.input} accessibilityLabel={label}
      value={value} onChangeText={change} editable={!busy} maxLength={numeric?20:100}
      keyboardType={numeric?'decimal-pad':'default'}/></>;
  }
  async function occur(plan,choice) {
    await call('recurring/'+plan.id+'/occurrences',{date:plan.nextDate,action:choice});
    await load();
  }
  return <View>{action('Back to Insights',close)}<Text style={s.heading}>Recurring transactions</Text>
    {!!notice && <Text style={s.muted}>{notice}</Text>}
    {draft ? <>
      {field('Name',draft.title,title=>edit({title}))}
      {field('Amount · '+currency,draft.amount,amount=>edit({amount}),true)}
      <Text style={s.field}>Transaction type</Text>
      {['EXPENSE','INCOME','TRANSFER'].map(type=><View key={type}>{action((type===draft.type?'✓ ':'')+type,()=>edit({
        type,categoryId:null,sourceAccountId:type==='INCOME'?null:accounts[0]?.id,
        destinationAccountId:type==='EXPENSE'?null:accounts[type==='TRANSFER'?1:0]?.id
      }))}</View>)}
      {draft.type!=='INCOME' && <><Text style={s.field}>From account</Text>{accounts.map(a=><View key={a.id}>{action((a.id===draft.sourceAccountId?'✓ ':'')+a.name,()=>edit({sourceAccountId:a.id}))}</View>)}</>}
      {draft.type!=='EXPENSE' && <><Text style={s.field}>To account</Text>{accounts.map(a=><View key={a.id}>{action((a.id===draft.destinationAccountId?'✓ ':'')+a.name,()=>edit({destinationAccountId:a.id}))}</View>)}</>}
      {draft.type!=='TRANSFER' && <><Text style={s.field}>Category</Text>
        {action(draft.categoryId===null?'✓ Uncategorized':'Uncategorized',()=>edit({categoryId:null}))}
        {categories.filter(c=>c.type===draft.type).map(c=><View key={c.id}>{action((c.id===draft.categoryId?'✓ ':'')+c.name,()=>edit({categoryId:c.id}))}</View>)}</>}
      {field('First due date · YYYY-MM-DD',draft.firstDate,firstDate=>edit({firstDate}))}
      <Text style={s.field}>Repeat</Text>{['DAILY','WEEKLY','MONTHLY','YEARLY'].map(frequency=><View key={frequency}>
        {action((frequency===draft.frequency?'✓ ':'')+frequency,()=>edit({frequency}))}</View>)}
      <Text style={s.field}>Remind me</Text>{[0,1,3,7].map(days=><View key={days}>{action((draft.reminderDays===days?'✓ ':'')+
        (days===0?'On the due date':days+' days before'),()=>edit({reminderDays:days}))}</View>)}
      <View style={row}><Text style={[s.field,{flex:1}]}>Automatically record due entries</Text>
        <Switch accessibilityLabel="Automatically record due entries" value={draft.autoPost} onValueChange={autoPost=>edit({autoPost})}/></View>
      <Text style={s.muted}>With automatic recording enabled, the server adds the entry to your ledger when due. Review mode waits for you to record or skip it.</Text>
      {draft.id||draft.replacesPlanId?<>
        <Text style={s.warning}>{draft.replacesPlanId?
          `Replacing ${draft.predecessorTitle}. Old history stays intact. First date must be ${draft.earliestDate} or later. The new plan starts paused until you resume it.`:
          'This edits future occurrences only. The plan stays paused until you resume it. Recorded history cannot be changed here.'}</Text>
        {action('Review plan changes',()=>run(async()=>{
          if(!draft.title.trim() || !decimal(draft.amount) || !/^\d{4}-\d{2}-\d{2}$/.test(draft.firstDate))
            throw Error('Enter a name, positive amount and date as YYYY-MM-DD.');
          if(draft.replacesPlanId && draft.firstDate<draft.earliestDate)
            throw Error('Choose a first due date no earlier than '+draft.earliestDate+'.');
          setDraft(previous=>({...previous,reviewed:true}));
        }))}
        {draft.reviewed&&<View style={s.item}>
          <Text style={s.title}>Confirm {draft.replacesPlanId?'successor':'changed plan'} · {draft.title}</Text>
          <Text style={s.muted}>{currency} {draft.amount} · {draft.type} · {draft.frequency} from {draft.firstDate}</Text>
          <Text style={s.muted}>From {accounts.find(a=>a.id===draft.sourceAccountId)?.name||'none'} · To {accounts.find(a=>a.id===draft.destinationAccountId)?.name||'none'} · {draft.autoPost?'automatic recording':'manual review'}</Text>
          {draft.replacesPlanId&&<Text style={s.warning}>The previous plan stays paused. This saves a new paused plan; no transaction is recorded now.</Text>}
          {action(draft.replacesPlanId?'Confirm successor plan':'Confirm plan changes',()=>run(save))}
        </View>}
      </>:action('Save recurring plan',()=>run(save))}{action('Cancel',()=>setDraft(null))}
    </> : <>
      {action('New recurring transaction',()=>run(begin))}
      {action('Refresh plans',()=>run(load))}
      {reminders.nativeReminders && <>
        {action('Enable device reminders',()=>run(async()=>{await reminders.enable(owner,plans || []);setNotice('Device reminders enabled for upcoming entries.');}))}
        {action('Disable device reminders',()=>run(async()=>{await reminders.stop();setNotice('Device reminders disabled.');}))}
      </>}
      {plans?.length===0 && <Text style={s.muted}>Create a schedule for rent, subscriptions, income or a regular transfer.</Text>}
      {plans?.map(plan=><View key={plan.id} style={s.item}>
        <Text style={s.title}>{plan.title} · {hidden?'••••':currency+' '+plan.amount}</Text>
        <Text style={s.muted}>{plan.type} · {plan.frequency} · Due {plan.nextDate} · {plan.paused?'Paused':plan.autoPost?'Automatic recording':'Review each occurrence'}</Text>
        {plan.reminderDue && <Text style={s.warning}>{plan.due?'Due now':'Upcoming reminder'}</Text>}
        {!!plan.lastError && <Text style={s.warning}>{plan.lastError}</Text>}
        {!plan.paused && plan.due && <>
          {action('Record '+plan.title,()=>run(()=>occur(plan,'RECORD')))}
          {action('Skip this occurrence',()=>run(()=>occur(plan,'SKIP')))}
        </>}
        {(!plan.paused||!plan.successorPlanId)&&action(plan.paused?'Resume '+plan.title:'Pause '+plan.title,()=>run(async()=>{
          await call('recurring/'+plan.id,{paused:!plan.paused},'PATCH');await load();
        }))}
        {plan.editable&&!hidden&&action('Edit future schedule for '+plan.title,()=>run(()=>beginEdit(plan)))}
        {plan.canSucceed&&!hidden&&action('Replace schedule for '+plan.title,()=>run(()=>beginSuccessor(plan)))}
        {plan.successorPlanId&&<Text style={s.muted}>Replaced by plan #{plan.successorPlanId}. This plan cannot resume.</Text>}
        {plan.replacesPlanId&&<Text style={s.muted}>Successor to plan #{plan.replacesPlanId}. Review before resuming.</Text>}
        {plan.paused&&!plan.editable&&!plan.canSucceed&&!plan.successorPlanId&&<Text style={s.muted}>This plan has occurrence history. Refresh before replacing its schedule.</Text>}
        {action('Show history for '+plan.title,()=>run(async()=>setHistory({title:plan.title,rows:await call('recurring/'+plan.id+'/history')})))}
      </View>)}
      {history && <><Text style={s.section}>{history.title} history</Text>
        {!history.rows.length && <Text style={s.muted}>No occurrences processed.</Text>}
        {history.rows.map(h=><Text key={h.date} style={s.muted}>{h.date} · {h.action}{h.transactionId?' · Entry #'+h.transactionId:''}</Text>)}</>}
    </>}
  </View>;
}
