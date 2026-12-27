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
      if(record.exactLimit) await request('budgets/'+record.id,token,{limitAmount},'PATCH');
      else await request('budgets',token,{categoryId:record.id,year:Math.floor(period/12),month:period%12+1,limitAmount});
    }
    await load();
  }
  const action=(label,go,disabled=false)=><Action key={label} label={label} go={go} disabled={busy || disabled}/>;
  return <View>{action(backLabel,close)}
    <Text style={s.heading}>Categories and budgets</Text>
    {draft ? <>
      <Text style={s.field}>{draft.kind==='category'?'Category name':'Monthly limit · '+(draft.record.categoryName || draft.record.name)+' · '+currency}</Text>
      <TextInput accessibilityLabel={draft.kind==='category'?'Category name':'Monthly limit'} style={s.input} value={value}
        editable={!busy} maxLength={draft.kind==='category'?100:20} keyboardType={draft.kind==='category'?'default':'decimal-pad'} onChangeText={setValue}/>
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
      <Text style={s.section}>Monthly budgets</Text>
      {budgets===null ? action('Load budgets',()=>run(()=>load())) : !budgets.length && <Text style={s.muted}>Choose an expense category below to set its first limit this month.</Text>}
      {budgets?.map(b=><View key={b.id} style={s.item}><Text style={s.title}>{b.categoryName}</Text>
        <Text style={s.muted}>Limit {money(b.exactLimit)} · Spent {money(b.exactSpent)}</Text>
        <Text style={s.title}>Remaining {money(b.exactRemaining)}{!hidden && ' · '+b.percentageUsed+'% used'}</Text>
        {b.exactRefunded!=='0.00' && <Text style={s.muted}>Gross {money(b.exactGross)} · Refunded {money(b.exactRefunded)}</Text>}
        {action('Edit limit',()=>open('budget',b))}</View>)}
      <Text style={s.section}>Categories</Text>{action('Create category',()=>open('category',null))}
      {categories.map(c=><View style={s.item} key={c.id}><Text style={s.title}>{c.name} · {c.type}</Text>
        {action('Edit category',()=>open('category',c))}
        {c.type==='EXPENSE' && budgets && !budgets.some(b=>b.categoryId===c.id) && action('Set monthly limit',()=>open('budget',c))}
      </View>)}
    </>}
  </View>;
}
