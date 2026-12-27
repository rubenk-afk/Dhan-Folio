import React,{useState,useEffect} from 'react';
import {View, PermissionsAndroid} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {randomUUID} from 'expo-crypto';
import {Button,s,} from './ui';
import {decimal} from './money';
import {request} from './api';
import detection from './detection';
export default function UpiReview({token,currency,run,busy,close,backLabel='Back to dashboard'}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [rows,setRows]=useState(null),[page,setPage]=useState(0),[draft,setDraft]=useState(null);
  const [accounts,setAccounts]=useState([]),[matches,setMatches]=useState([]);
  const call=(path,data,method)=>request(path,token,data,method);
  const action=(label,go,disabled=false)=><Button label={label} disabled={busy||disabled} style={s.link} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  async function load(next=page){
    const data=await call('upi/captures?page='+next);
    setRows(data);setPage(next);setDraft(null);
  }
  useEffect(()=>{run(()=>load());},[]);
  async function sync(){
    if(currency!=='INR') throw Error('UPI detection requires an INR ledger.');
    for(const item of JSON.parse(detection.read(token.sessionId))){
      await call('upi/captures',item);detection.ack(token.sessionId,item.clientEventId);
    }
    await load(0);
  }
  async function review(row){
    const [a,m]=await Promise.all([call('accounts'),call('upi/review/'+row.id+'/matches')]);
    setAccounts(a);setMatches(m);setDraft({...row,amount:row.exactAmount,accountId:null,allow:false});
  }
  async function decide(actionName,existingTransactionId){
    const input={captureId:draft.id,action:actionName};
    if(actionName==='LINK_EXISTING') input.existingTransactionId=existingTransactionId;
    if(actionName==='CONFIRM'){
      const amount=decimal(draft.amount);
      if(!amount || !draft.accountId || draft.direction==='UNKNOWN') throw Error('Choose an account, direction and positive amount.');
      Object.assign(input,{accountId:draft.accountId,correctedAmount:amount,correctedDirection:draft.direction,allowPotentialDuplicate:draft.allow});
    }
    try{await call('upi/review',input);await load();}
    catch(e){if(e.status===409) throw Error('Review conflict. Refresh the inbox, check matches, or dismiss a repeated reference.');throw e;}
  }
  async function sample(){
    const referenceId='DEMO'+Date.now();
    const base={amount:'25.50',direction:'DEBIT',occurredAt:new Date().toISOString(),referenceId,counterparty:'Demo canteen'};
    await call('upi/captures',{...base,sourcePackage:'com.google.android.apps.nbu.paisa.user',clientEventId:randomUUID()});
    await call('upi/captures',{...base,sourcePackage:'android.sms',clientEventId:randomUUID()});
    await load(0);
  }
  return <View>{action(backLabel,close)}<Text style={s.heading}>UPI review</Text>
    <Text style={s.muted}>Check each detected payment against your bank before recording it.</Text>
    {currency!=='INR'?<Text style={s.warning}>Use an INR ledger for UPI amounts.</Text>:<>
    {detection ? <>
      <Text style={s.field}>Optional Android detection</Text>
      <Text style={s.muted}>Enable collection of new UPI alerts. Parsed amounts, directions and references wait locally until you sync. The queue holds up to 200 alerts.</Text>
      {action('Enable Google Pay notifications',()=>run(async()=>{detection.configure(token.sessionId,false,true);detection.settings();}))}
      {action('Enable SMS and notifications',()=>run(async()=>{
        const granted=await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.RECEIVE_SMS);
        if(granted!=='granted') throw Error('SMS access was declined. You can keep using manual entries.');
        detection.configure(token.sessionId,true,true);detection.settings();
      }))}
      {action('Stop detection and clear local queue',()=>{detection.configure('',false,false);})}
      {action('Sync detected alerts',()=>run(sync))}
    </>:<Text style={s.muted}>Android detection needs the native development build. Use the sample to try review on this device.</Text>}
    {action('Create two fictional matching alerts',()=>run(sample))}
    </>}
    {action('Refresh inbox',()=>run(()=>load(0)))}
    {draft ? <>
      <Text style={s.title}>{draft.sourcePackage} · {draft.referenceId || 'No reference'} · {draft.status}</Text>
      <Text style={s.field}>Amount · INR</Text><TextInput accessibilityLabel="Detected amount" style={s.input} value={draft.amount}
        keyboardType="decimal-pad" onChangeText={amount=>setDraft({...draft,amount})}/>
      {['DEBIT','CREDIT'].map(direction=><View key={direction}>{action((direction===draft.direction?'✓ ':'')+direction,()=>setDraft({...draft,direction}))}</View>)}
      {accounts.map(a=><View key={a.id}>{action((draft.accountId===a.id?'✓ ':'')+a.name,()=>setDraft({...draft,accountId:a.id}))}</View>)}
      {!!draft.possibleDuplicateOfCaptureId && <Text style={s.warning}>Possible duplicate of alert #{draft.possibleDuplicateOfCaptureId}</Text>}
      {matches.map(m=><View key={m.transactionId}>{action('Link existing '+m.description+' · INR '+m.exactAmount,()=>run(()=>decide('LINK_EXISTING',m.transactionId)))}</View>)}
      {action(draft.allow?'✓ I verified this is a separate payment':'I verified this is a separate payment',()=>setDraft({...draft,allow:!draft.allow}))}
      {action('Confirm reviewed transaction',()=>run(()=>decide('CONFIRM')),currency!=='INR')}
      {action('Dismiss alert',()=>run(()=>decide('DISMISS')))}
      {action('Back to inbox',()=>setDraft(null))}
    </>:<>
      {!rows?.items.length && <Text style={s.muted}>No captures on this page.</Text>}
      {rows?.items.map(r=><View key={r.id} style={s.item}><Text style={s.title}>INR {r.exactAmount} · {r.direction}</Text>
        <Text style={s.muted}>{r.sourcePackage} · {r.status}</Text>
        {['PENDING_REVIEW','POSSIBLE_DUPLICATE'].includes(r.status) && action('Review alert #'+r.id,()=>run(()=>review(r)))}</View>)}
      {action('Previous page',()=>run(()=>load(page-1)),page===0)}
      {action('Next page',()=>run(()=>load(page+1)),!rows?.hasNext)}
    </>}
  </View>;
}
