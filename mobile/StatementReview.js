import React,{useEffect,useState} from 'react';
import {View,Platform,Share} from 'react-native';
import {Text,TextInput,useTheme,Button} from './ui';
import {request} from './api';
import statement from './statementCsv';
import {decimal} from './money';
import {randomUUID} from 'expo-crypto';

export default function StatementReview({token,run,busy,close,hidden}){
  const {s,spread}=useTheme();
  const [accounts,setAccounts]=useState([]),[transactions,setTransactions]=useState([]);
  const [account,setAccount]=useState(null),[input,setInput]=useState(''),[rows,setRows]=useState(null),[message,setMessage]=useState('');
  const [actual,setActual]=useState(''),[note,setNote]=useState(''),[balanceReview,setBalanceReview]=useState(null);
  useEffect(()=>{if(!hidden)run(async()=>{const [a,t]=await Promise.all([request('accounts',token),request('transactions',token)]);
    setAccounts(a);setTransactions(t);setAccount(a[0]?.id??null);});},[hidden]);
  const action=(label,go)=><Button label={label} style={s.link} disabled={busy} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  function preview(){
    try{if(account==null)throw Error('Choose an account.');
      const result=statement.compare(statement.parse(input),transactions,account);setRows(result);setMessage('Review only. Nothing was imported or added to your ledger.');
    }catch(e){setRows(null);setMessage(e.message);}
  }
  async function exportCsv(){
    if(account==null)throw Error('Choose an account.');
    const csv=statement.exportLedger(transactions,account);
    if(Platform.OS!=='web'){await Share.share({message:csv,title:'Dhan Folio ledger CSV'});return;}
    const url=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}));
    const link=document.createElement('a');link.href=url;link.download='Dhan-Folio-ledger-'+account+'.csv';
    document.body.appendChild(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
  }
  async function reviewBalance(){
    const amount=decimal(actual,true);
    if(account==null || !amount)throw Error('Choose an account and enter a valid nonnegative bank balance.');
    if(note.length>255)throw Error('Keep the reconciliation note under 256 characters.');
    const fresh=await request('accounts',token);setAccounts(fresh);
    const selected=fresh.find(a=>a.id===account);
    if(!selected || selected.archived || selected.type==='CREDIT_CARD')throw Error('Choose an active supported account.');
    if(amount===selected.balance)throw Error('The ledger already equals the balance you entered.');
    setBalanceReview({accountId:account,accountName:selected.name,currency:selected.currency,
      expectedBalance:selected.balance,actualBalance:amount,note:note.trim(),requestId:randomUUID()});
  }
  async function confirmBalance(){
    const review=balanceReview;if(!review)return;
    await request('accounts/'+review.accountId+'/reconciliations',token,{
      requestId:review.requestId,expectedBalance:review.expectedBalance,
      actualBalance:review.actualBalance,note:review.note});
    setAccounts(await request('accounts',token));setBalanceReview(null);setActual('');setNote('');
    setMessage('Account balance adjusted and added to reconciliation history. Statement rows were not posted.');
  }
  if(hidden)return <View>{action('Back to Profile',close)}<Text style={s.heading}>Compare statement CSV</Text>
    <Text style={s.muted}>Show amounts on the dashboard before comparing or exporting financial data.</Text></View>;
  return <View>{action('Back to Profile',close)}
    <Text style={s.heading}>Compare statement CSV</Text>
    <Text style={s.muted}>Paste a bank statement with date,description,debit,credit columns. Dates use YYYY-MM-DD and amounts use two decimal places. Comparing rows never changes balances or creates transactions. A separate confirmed balance adjustment is below.</Text>
    <Text style={s.field}>Account</Text>
    {accounts.map(a=><View key={a.id}>{action((a.id===account?'✓ ':'')+a.name+' · '+a.currency+' · '+a.balance,()=>{setAccount(a.id);setRows(null);setBalanceReview(null);})}</View>)}
    <Text style={s.field}>Statement CSV</Text>
    <TextInput accessibilityLabel="Statement CSV" multiline style={[s.input,{minHeight:130,textAlignVertical:'top'}]}
      value={input} onChangeText={v=>{setInput(v);setRows(null);}} placeholder={'date,description,debit,credit\n2026-01-15,Sample shop,12.50,'}/>
    {action('Compare rows',preview)}
    {action(Platform.OS==='web'?'Download ledger CSV':'Share ledger CSV',()=>run(exportCsv))}
    {!!message&&<Text style={s.muted}>{message}</Text>}
    {rows&&<><Text style={s.section}>Review · {rows.length} rows</Text>
      {rows.map(r=><View key={r.line} style={[s.item,spread]}><Text style={[s.title,{flex:1}]}>{r.date} · {r.description}</Text>
        <Text>{r.direction==='debit'?'−':'+'}{r.debit||r.credit} · {r.status}</Text></View>)}
      <Text style={s.muted}>“Possible match” uses account, date, direction and exact amount. Confirm against the bank before making any manual correction. Unmatched, repeated and ambiguous rows remain here for review; this preview does not post them.</Text>
    </>}
    <Text style={s.heading}>Bank balance reconciliation</Text>
    <Text style={s.muted}>Enter the actual cleared balance shown by your bank for the selected account. This creates one explicit balance adjustment and history record; it does not import CSV rows or prove settlement.</Text>
    <TextInput accessibilityLabel="Actual bank balance" style={s.input} keyboardType="decimal-pad" value={actual}
      onChangeText={v=>{setActual(v);setBalanceReview(null);}} placeholder="Actual cleared balance"/>
    <TextInput accessibilityLabel="Reconciliation note" style={s.input} value={note} maxLength={255}
      onChangeText={v=>{setNote(v);setBalanceReview(null);}} placeholder="Optional statement date or note"/>
    {action('Review balance adjustment',()=>run(reviewBalance))}
    {balanceReview&&<View style={s.item}>
      <Text style={s.title}>Review · {balanceReview.accountName}</Text>
      <Text style={s.muted}>Ledger balance · {balanceReview.currency} {balanceReview.expectedBalance}</Text>
      <Text style={s.muted}>Bank balance entered · {balanceReview.currency} {balanceReview.actualBalance}</Text>
      <Text style={s.warning}>Only confirm after checking the bank. If the ledger changes before confirmation, the server rejects this adjustment.</Text>
      {action('Confirm balance adjustment',()=>run(confirmBalance))}
    </View>}
  </View>;
}
