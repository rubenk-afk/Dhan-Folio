import React,{useEffect,useRef,useState} from 'react';
import {View,Linking,Platform} from 'react-native';
import {CameraView,useCameraPermissions} from 'expo-camera';
import {randomUUID} from 'expo-crypto';
import {Text,TextInput,Button,useTheme} from './ui';
import {request} from './api';
import {readHandoff,writeHandoff,clearHandoff} from './handoffStorage';
import {parseRecipient,paymentUrl} from './upiHandoff';

export default function PayHandoff({token,currency,onReview}) {
  const {s}=useTheme();
  const [recipient,setRecipient]=useState(''),[amount,setAmount]=useState('');
  const [draft,setDraft]=useState(null),[busy,setBusy]=useState(false),[error,setError]=useState('');
  const [scanning,setScanning]=useState(false),[permission,requestPermission]=useCameraPermissions();
  const scanLock=useRef(false);
  const parsed=(()=>{try{return parseRecipient(recipient);}catch{return null;}})();
  useEffect(()=>{let active=true;readHandoff(token.sessionId).then(value=>{if(active)setDraft(value);})
    .catch(()=>{if(active)setError('Saved payment could not be loaded.');});return()=>{active=false;};},[token.sessionId]);
  async function start() {
    setBusy(true);setError('');
    try {
      if(Platform.OS!=='android') throw Error('External UPI payment is available on Android.');
      if(currency!=='INR') throw Error('Choose an INR ledger for UPI payments.');
      const payee=parseRecipient(recipient),checkedAmount=payee.fixedAmount||amount.trim();
      const url=paymentUrl(payee,checkedAmount);
      const pending={id:randomUUID(),address:payee.address,name:payee.name,amount:checkedAmount,createdAt:new Date().toISOString()};
      await writeHandoff(token.sessionId,pending);setDraft(pending);
      await Linking.openURL(url);
    } catch(failure){setError(failure.message||'Could not open a UPI app. Your draft remains pending.');}
    finally{setBusy(false);}
  }
  async function openScanner(){
    setError('');
    if(Platform.OS!=='android'){setError('Camera QR scanning is available on Android.');return;}
    try {
      const result=permission?.granted?permission:await requestPermission();
      if(!result.granted){setError('Camera access was declined. You can enter a UPI ID or paste QR text.');return;}
      scanLock.current=false;setScanning(true);
    }catch{setError('Camera could not open. You can enter a UPI ID or paste QR text.');}
  }
  function scanned(event){
    if(scanLock.current)return;
    scanLock.current=true;
    setScanning(false);
    try {
      const payee=parseRecipient(event.data);
      if(!payee.qr)throw Error('Scan a UPI payment QR code.');
      setRecipient(payee.qr);setAmount(payee.fixedAmount||'');setError('');
    }catch(failure){setError(failure.message||'Unsupported payment QR.');}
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
    <Text style={s.muted}>Scan or paste a UPI payment QR, or enter a UPI ID. Check the recipient and amount in your payment app before authorizing.</Text>
    {draft?<>
      <Text style={s.title}>Pending · INR {draft.amount} · {draft.name||draft.address}</Text>
      <Text style={s.muted}>Returning to Dhan Folio does not prove a payment. Check your bank or UPI history. Only a payment you verified should enter review.</Text>
      <Button label="I checked my bank: send to review" style={s.link} disabled={busy} onPress={verified}><Text style={s.linkText}>I checked my bank: send to review</Text></Button>
      <Button label="Cancelled or not paid" style={s.link} disabled={busy} onPress={cancel}><Text style={s.linkText}>Cancelled or not paid</Text></Button>
    </>:<>
      {scanning?<>
        <CameraView style={{height:280,marginTop:16}} facing="back" barcodeScannerSettings={{barcodeTypes:['qr']}}
          onBarcodeScanned={scanned} onMountError={()=>{scanLock.current=true;setScanning(false);setError('Camera could not start. Paste the QR text or enter a UPI ID.');}}/>
        <Button label="Cancel QR scan" style={s.link} onPress={()=>{scanLock.current=true;setScanning(false);}}><Text style={s.linkText}>Cancel QR scan</Text></Button>
      </>:<Button label="Scan payment QR" style={s.link} disabled={busy||currency!=='INR'||Platform.OS!=='android'} onPress={openScanner}><Text style={s.linkText}>Scan payment QR</Text></Button>}
      <Text style={s.field}>UPI ID or payment QR text</Text><TextInput style={s.input} accessibilityLabel="UPI ID or payment QR text" value={recipient} onChangeText={setRecipient} autoCapitalize="none" autoCorrect={false}/>
      {!!parsed?.qr&&<Text style={s.muted}>QR payee: {parsed.name} · {parsed.address}{parsed.reference?' · Reference: '+parsed.reference:''}</Text>}
      <Text style={s.field}>Amount · INR{parsed?.fixedAmount?' (fixed by QR)':''}</Text><TextInput style={s.input} accessibilityLabel="UPI amount" value={parsed?.fixedAmount||amount} onChangeText={setAmount} editable={!parsed?.fixedAmount} keyboardType="decimal-pad"/>
      <Button label="Open UPI app" style={s.link} disabled={busy||currency!=='INR'||Platform.OS!=='android'} onPress={start}><Text style={s.linkText}>Open UPI app</Text></Button>
    </>}
    {!!error&&<Text style={s.warning}>{error}</Text>}
  </View>;
}
