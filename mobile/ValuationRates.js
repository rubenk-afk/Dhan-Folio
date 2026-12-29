import React,{useEffect,useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme,Button} from './ui';
import {request} from './api';
import {randomUUID} from 'expo-crypto';
import {kolkataToday} from './valuationDate';

export default function ValuationRates({token,currency,hidden,run,busy,close}){
  const {s}=useTheme();
  const [accounts,setAccounts]=useState([]),[rates,setRates]=useState([]),[draft,setDraft]=useState(null),[confirm,setConfirm]=useState(false);
  async function load(){
    const [a,r]=await Promise.all([request('accounts',token),request('fx/valuation-rates',token)]);
    setAccounts(a.filter(x=>x.currency!==currency));setRates(r);setDraft(null);setConfirm(false);
  }
  useEffect(()=>{run(load);},[]);
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}>
    <Text style={s.linkText}>{label}</Text></Button>;
  function edit(update){setDraft({...draft,...update});setConfirm(false);}
  async function save(){
    if(!/^\d{4}-\d{2}-\d{2}$/.test(draft.rateDate) ||
       !/^\d{1,12}(\.\d{1,12})?$/.test(draft.ledgerPerUnit) || !/[1-9]/.test(draft.ledgerPerUnit))
      throw Error('Enter a date as YYYY-MM-DD and a positive rate with at most 12 decimals.');
    await request('fx/valuation-rates',token,draft,'POST');await load();
  }
  const currencies=[...new Set(accounts.map(a=>a.currency))];
  return <View>{action('Back to Home',close)}
    <Text style={s.heading}>Manual valuation rates</Text>
    <Text style={s.muted}>For estimates only. Enter how many {currency} one foreign unit was worth on the stated date. No rate is fetched, no account balance changes and no money moves. Estimates disappear after seven days until you enter a fresh rate.</Text>
    {draft? <>
      <Text style={s.field}>Foreign currency</Text>
      {currencies.map(code=><View key={code}>{action((draft.currency===code?'✓ ':'')+code,()=>edit({currency:code}))}</View>)}
      <Text style={s.field}>Rate date · YYYY-MM-DD</Text>
      <TextInput accessibilityLabel="Rate date" style={s.input} value={draft.rateDate} onChangeText={value=>edit({rateDate:value})} editable={!busy}/>
      <Text style={s.field}>{currency} per 1 {draft.currency}</Text>
      <TextInput accessibilityLabel="Manual valuation rate" style={s.input} value={draft.ledgerPerUnit}
        onChangeText={value=>edit({ledgerPerUnit:value})} keyboardType="decimal-pad" editable={!busy}/>
      {confirm&&<Text style={s.muted}>Review: 1 {draft.currency} ≈ {draft.ledgerPerUnit} {currency} on {draft.rateDate}. This will affect estimates, including all active accounts in that currency. It will not alter their balances.</Text>}
      {action(confirm?'Confirm manual rate':'Review manual rate',()=>confirm?run(save):setConfirm(true))}
      {action('Cancel',()=>setDraft(null))}
    </>:<>
      {action('Enter manual rate',()=>setDraft({requestId:randomUUID(),currency:currencies[0],rateDate:kolkataToday(),ledgerPerUnit:''}),!currencies.length)}
      {!currencies.length&&<Text style={s.muted}>Create a foreign-currency account first.</Text>}
      {rates.map(rate=><View key={rate.id} style={s.item}>
        <Text style={s.title}>1 {rate.currency} → {hidden?'••••':rate.ledgerPerUnit+' '+rate.ledgerCurrency}</Text>
        <Text style={s.muted}>Manual rate dated {rate.rateDate} · recorded {new Date(rate.recordedAt).toLocaleDateString('en-IN')}</Text>
      </View>)}
    </>}
  </View>;
}
