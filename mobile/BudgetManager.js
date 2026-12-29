import React,{useState,useEffect} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {Button,s,spread,} from './ui';
import {request} from './api';
import {decimal} from './money';

function Action({label,go,disabled}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <Button label={label} disabled={disabled} style={s.link} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
}
import {monthNow} from './month';
export default function BudgetManager({token,currency,hidden,run,busy,close,backLabel='Back to dashboard'}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [period,setPeriod]=useState(monthNow);
  const [categories,setCategories]=useState([]);
  const [budgets,setBudgets]=useState(null);
  const [draft,setDraft]=useState(null);
  const [value,setValue]=useState('');
  const [type,setType]=useState('EXPENSE');
  const [rollover,setRollover]=useState('NONE');
  const [planned,setPlanned]=useState('0.00');
  const [custom,setCustom]=useState(false);
  const [from,setFrom]=useState('');
  const [through,setThrough]=useState('');
  const [confirm,setConfirm]=useState(false);
  const money=v=>hidden?'••••':currency+' '+v;
  async function load(next=period){
    const [cats,limits]=await Promise.all([request('categories',token),
      request('budgets?year='+Math.floor(next/12)+'&month='+(next%12+1),token)]);
    setCategories(cats);setBudgets(limits);setPeriod(next);setDraft(null);
  }
  useEffect(()=>{run(()=>load());},[]);
  function open(kind,record){
    setDraft({kind,record});setConfirm(false);setType(record?.type || 'EXPENSE');
    setValue(kind==='category'?(record?.name || ''):(record?.exactLimit || ''));
    setRollover(record?.rolloverMode || 'NONE');setPlanned(record?.exactPlanned || '0.00');
    setCustom(!!record?.periodStart && (record.periodStart!==`${Math.floor(period/12)}-${String(period%12+1).padStart(2,'0')}-01` ||
      record.periodEnd!==new Date(Date.UTC(Math.floor(period/12),period%12+1,0)).toISOString().slice(0,10)));
    setFrom(record?.periodStart || '');setThrough(record?.periodEnd || '');
  }
  async function save(){
    const {kind,record}=draft;
    if(kind==='category'){
      const name=value.trim();
      if(!name) throw Error('Enter a category name.');
      await request(record?'categories/'+record.id:'categories',token,record?{name}:{name,type},record?'PATCH':'POST');
    }else{
      const limitAmount=decimal(value);
      if(!limitAmount) throw Error('Enter a positive limit with up to two decimal places.');
      const plannedAmount=decimal(planned,true);
      if(!plannedAmount) throw Error('Enter planned future expenses as zero or more with up to two decimal places.');
      if(custom && (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(through)))
        throw Error('Enter both custom dates as YYYY-MM-DD.');
      const options={limitAmount,plannedAmount,rolloverMode:rollover,
        ...(custom?{periodStart:from,periodEnd:through}:{})};
      if(record.exactLimit) await request('budgets/'+record.id,token,{...options,calendarPeriod:!custom},'PATCH');
      else await request('budgets',token,{categoryId:record.id,year:Math.floor(period/12),month:period%12+1,...options});
    }
    await load();
  }
  const action=(label,go,disabled=false)=><Action key={label} label={label} go={go} disabled={busy || disabled}/>;
  return <View>{action(backLabel,close)}
    <Text style={s.heading}>Categories and budgets</Text>
    {draft ? <>
      <Text style={s.field}>{draft.kind==='category'?'Category name':'Budget limit · '+(draft.record.categoryName || draft.record.name)+' · '+currency}</Text>
      <TextInput accessibilityLabel={draft.kind==='category'?'Category name':'Budget limit'} style={s.input} value={value}
        editable={!busy} maxLength={draft.kind==='category'?100:20} keyboardType={draft.kind==='category'?'default':'decimal-pad'} onChangeText={setValue}/>
      {draft.kind==='budget' && <>
        <Text style={s.field}>Rollover from the previous month</Text>
        {['NONE','POSITIVE_ONLY','FULL'].map(mode=>action((rollover===mode?'✓ ':'')+
          ({NONE:'No rollover',POSITIVE_ONLY:'Unused only',FULL:'Full, including overspend'}[mode]),()=>setRollover(mode)))}
        <Text style={s.field}>Planned future expenses · {currency}</Text>
        <TextInput accessibilityLabel="Planned future expenses" style={s.input} value={planned}
          keyboardType="decimal-pad" maxLength={20} onChangeText={setPlanned}/>
        {action(custom?'Use calendar month':'Use custom dates',()=>setCustom(!custom))}
        {custom && <><Text style={s.field}>Period start · YYYY-MM-DD</Text>
          <TextInput accessibilityLabel="Budget period start" style={s.input} value={from} onChangeText={setFrom}/>
          <Text style={s.field}>Period end · YYYY-MM-DD</Text>
          <TextInput accessibilityLabel="Budget period end" style={s.input} value={through} onChangeText={setThrough}/></>}
      </>}
      {draft.kind==='category' && !draft.record && <View style={spread}>{['EXPENSE','INCOME'].map(t=>action((t===type?'✓ ':'')+t,()=>setType(t)))}</View>}
      {action('Save',()=>run(save))}
      {draft.kind==='category' && draft.record && action(confirm?'Confirm archive':'Archive category',()=>confirm?run(async()=>{
        await request('categories/'+draft.record.id,token,null,'DELETE');await load();
      }):setConfirm(true))}
      {action('Back to budgets',()=>setDraft(null))}
    </> : <>
      <View style={spread}>{action('Previous month',()=>run(()=>load(period-1)),period<=24000)}
        <Text style={s.title}>{Math.floor(period/12)} / {String(period%12+1).padStart(2,'0')}</Text>
        {action('Next month',()=>run(()=>load(period+1)),period>=2100*12+11)}</View>
      <Text style={s.section}>Budgets</Text>
      {budgets?.length>0 && <Text style={s.muted}>{budgets[0].spendingBasis==='PERSONAL_SHARE'?'Spent uses your share of linked and categorized group bills; refunds reduce the original purchase period.':'Spent uses cash paid from your accounts; refunds reduce the original purchase period.'}</Text>}
      {budgets===null ? action('Load budgets',()=>run(()=>load())) : !budgets.length && <Text style={s.muted}>Choose an expense category below to set its first limit this month.</Text>}
      {budgets?.map(b=><View key={b.id} style={s.item}><Text style={s.title}>{b.categoryName}</Text>
        <Text style={s.muted}>Limit {money(b.exactLimit)} · Spent {money(b.exactSpent)}</Text>
        <Text style={s.muted}>{b.periodStart} – {b.periodEnd} · {b.rolloverMode.replace('_',' ').toLowerCase()}</Text>
        {b.exactCarryIn!=='0.00' && <Text style={s.muted}>Carry {money(b.exactCarryIn)} · Effective limit {money(b.exactEffectiveLimit)}</Text>}
        <Text style={s.title}>Remaining {money(b.exactRemaining)}{!hidden && ' · '+b.percentageUsed+'% of base used'}</Text>
        <Text style={s.muted}>Projected {money(b.exactProjected)} · Planned {money(b.exactPlanned)} · Daily allowance {money(b.exactDailyAllowance)}</Text>
        <Text style={s.muted}>Pacing · {b.pacingStatus.replace('_',' ').toLowerCase()}</Text>
        {b.exactRefunded!=='0.00' && <Text style={s.muted}>Gross {money(b.exactGross)} · Refunded {money(b.exactRefunded)}</Text>}
        {action('Edit limit',()=>open('budget',b))}</View>)}
      <Text style={s.section}>Categories</Text>{action('Create category',()=>open('category',null))}
      {categories.map(c=><View style={s.item} key={c.id}><Text style={s.title}>{c.name} · {c.type}</Text>
        {action('Edit category',()=>open('category',c))}
        {c.type==='EXPENSE' && budgets && !budgets.some(b=>b.categoryId===c.id) && action('Set budget',()=>open('budget',c))}
      </View>)}
    </>}
  </View>;
}
