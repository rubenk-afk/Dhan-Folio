import React,{useEffect,useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme,Button} from './ui';
import {request} from './api';
import {decimal} from './money';
import {randomUUID} from 'expo-crypto';

export default function FxTransferManager({token,hidden,run,busy,close}){
  const {s}=useTheme();
  const [accounts,setAccounts]=useState([]),[history,setHistory]=useState([]),[fees,setFees]=useState([]),[draft,setDraft]=useState(null),[confirm,setConfirm]=useState(false);
  async function load(){
    const today=new Date();const parts=Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit'}).formatToParts(today);
    const value=type=>parts.find(part=>part.type===type).value;
    const monthPath='fx/transfers/fees?year='+value('year')+'&month='+Number(value('month'));
    const [a,h,f]=await Promise.all([request('accounts',token),request('fx/transfers',token),request(monthPath,token)]);
    setAccounts(a.filter(x=>x.type!=='CREDIT_CARD'));setHistory(h);setFees(f);setDraft(null);setConfirm(false);}
  useEffect(()=>{run(load);},[]);
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  function open(){setDraft({requestId:randomUUID(),sourceAccountId:accounts[0]?.id,destinationAccountId:accounts[1]?.id,
    sourceAmount:'',destinationAmount:'',rate:'',sourceFee:'0.00'});setConfirm(false);}
  function edit(changes){setDraft({...draft,...changes});setConfirm(false);}
  async function save(){
    const sourceAmount=decimal(draft.sourceAmount),destinationAmount=decimal(draft.destinationAmount),sourceFee=decimal(draft.sourceFee,true);
    if(!sourceAmount||!destinationAmount||!sourceFee||!/^\d{1,12}(\.\d{1,12})?$/.test(draft.rate)||Number(draft.rate)<=0)
      throw Error('Enter exact source and destination amounts, a positive manual rate and a nonnegative fee.');
    await request('fx/transfers',token,{...draft,sourceAmount,destinationAmount,sourceFee},'POST');await load();
  }
  const field=(label,key)=><><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label} style={s.input}
    value={draft[key]} onChangeText={value=>edit({[key]:value})} keyboardType="decimal-pad" editable={!busy}/></>;
  const chosen=id=>accounts.find(a=>a.id===id);
  return <View>{action('Back to Pay',close)}<Text style={s.heading}>Currency transfers</Text>
    <Text style={s.muted}>Record a transfer already made between your own accounts. Enter both actual amounts and your manual rate. No rate is fetched and no payment is sent.</Text>
    {draft?<>
      <Text style={s.field}>Source account</Text>{accounts.map(a=><View key={'s'+a.id}>{action((draft.sourceAccountId===a.id?'✓ ':'')+a.name+' · '+a.currency,()=>edit({sourceAccountId:a.id}))}</View>)}
      <Text style={s.field}>Destination account</Text>{accounts.map(a=><View key={'d'+a.id}>{action((draft.destinationAccountId===a.id?'✓ ':'')+a.name+' · '+a.currency,()=>edit({destinationAccountId:a.id}))}</View>)}
      {field('Source amount · '+(chosen(draft.sourceAccountId)?.currency||''),'sourceAmount')}
      {field('Destination amount · '+(chosen(draft.destinationAccountId)?.currency||''),'destinationAmount')}
      {field('Rate · destination units per one source unit','rate')}
      {field('Fee charged to source account','sourceFee')}
      <Text style={s.muted}>The destination amount must equal source amount × rate rounded to two decimals. The source account loses its amount plus fee.</Text>
      {action(confirm?'Confirm recorded transfer':'Review currency transfer',()=>confirm?run(save):setConfirm(true))}
      {action('Cancel',()=>setDraft(null))}
    </>:<>
      {action('Record currency transfer',open,accounts.length<2)}
      <Text style={s.section}>Transfer fees · this month</Text>
      <Text style={s.muted}>Actual source-account fees, grouped by their original currency. They are already deducted from account balances and are not added to spending categories.</Text>
      {fees.length===0&&<Text style={s.muted}>No recorded transfer fees this month.</Text>}
      {fees.map(f=><Text key={f.currency} style={s.muted}>{f.currency} · {hidden?'••••':f.amount}</Text>)}
      {history.map(t=><View key={t.id} style={s.item}><Text style={s.title}>{t.sourceCurrency} → {t.destinationCurrency}</Text>
        <Text style={s.muted}>{hidden?'••••':t.sourceAmount+' '+t.sourceCurrency+' → '+t.destinationAmount+' '+t.destinationCurrency}</Text>
        <Text style={s.muted}>Manual rate {t.rate} · source fee {hidden?'••••':t.sourceFee+' '+t.sourceCurrency}</Text></View>)}
    </>}
  </View>;
}
