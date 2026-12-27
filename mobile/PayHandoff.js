import React,{useEffect,useState} from 'react';
import {View,Linking,Platform} from 'react-native';
import {randomUUID} from 'expo-crypto';
import {Text,TextInput,Button,useTheme} from './ui';
import {request} from './api';
import {readHandoff,writeHandoff,clearHandoff} from './handoffStorage';
import {parseRecipient,paymentUrl} from './upiHandoff';

export default function PayHandoff({token,currency,onReview}) {
  const {s}=useTheme();
  const [recipient,setRecipient]=useState(''),[amount,setAmount]=useState('');
  const [draft,setDraft]=useState(null),[busy,setBusy]=useState(false),[error,setError]=useState('');
  useEffect(()=>{let active=true;readHandoff(token.sessionId).then(value=>{if(active)setDraft(value);})
    .catch(()=>{if(active)setError('Saved payment could not be loaded.');});return()=>{active=false;};},[token.sessionId]);
  async function start() {
    setBusy(true);setError('');
    try {
      if(Platform.OS!=='android') throw Error('External UPI payment is available on Android.');
      if(currency!=='INR') throw Error('Choose an INR ledger for UPI payments.');
      const payee=parseRecipient(recipient),url=paymentUrl(payee,amount.trim());
      const pending={id:randomUUID(),address:payee.address,name:payee.name,amount:amount.trim(),createdAt:new Date().toISOString()};
      await writeHandoff(token.sessionId,pending);setDraft(pending);
      await Linking.openURL(url);
    } catch(failure){setError(failure.message||'Could not open a UPI app. Your draft remains pending.');}
    finally{setBusy(false);}
  }
  async function cancel(){setBusy(true);try{await clearHandoff(token.sessionId);setDraft(null);setError('');}catch{setError('Could not clear the pending payment.');}finally{setBusy(false);}}
  async function verified(){setBusy(true);setError('');try{
    await request('upi/captures',token,{
      clientEventId:draft.id,direction:'DEBIT',amount:draft.amount,
      counterparty:draft.name||draft.address,sourcePackage:'dev.dhanfolio.handoff',occurredAt:draft.createdAt
    });
    await clearHandoff(token.sessionId);setDraft(null);onReview();
  }catch(failure){setError(failure.message||'Could not send this payment for review. Retry with the same draft.');}
  finally{setBusy(false);}}
  return <View style={s.item}>
    <Text style={s.section}>Pay in a UPI app</Text>
    <Text style={s.muted}>Paste a UPI payment QR text or enter a UPI ID. Check the recipient and amount in your payment app before authorizing.</Text>
    {draft?<>
      <Text style={s.title}>Pending · INR {draft.amount} · {draft.name||draft.address}</Text>
      <Text style={s.muted}>Returning to Dhan Folio does not prove a payment. Check your bank or UPI history. Only a payment you verified should enter review.</Text>
      <Button label="I checked my bank: send to review" style={s.link} disabled={busy} onPress={verified}><Text style={s.linkText}>I checked my bank: send to review</Text></Button>
      <Button label="Cancelled or not paid" style={s.link} disabled={busy} onPress={cancel}><Text style={s.linkText}>Cancelled or not paid</Text></Button>
    </>:<>
      <Text style={s.field}>UPI ID or payment QR text</Text><TextInput style={s.input} accessibilityLabel="UPI ID or payment QR text" value={recipient} onChangeText={setRecipient} autoCapitalize="none" autoCorrect={false}/>
      <Text style={s.field}>Amount · INR</Text><TextInput style={s.input} accessibilityLabel="UPI amount" value={amount} onChangeText={setAmount} keyboardType="decimal-pad"/>
      <Button label="Open UPI app" style={s.link} disabled={busy||currency!=='INR'||Platform.OS!=='android'} onPress={start}><Text style={s.linkText}>Open UPI app</Text></Button>
    </>}
    {!!error&&<Text style={s.warning}>{error}</Text>}
  </View>;
}
