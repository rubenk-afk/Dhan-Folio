import React,{useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,Button,useTheme} from './ui';
import {request} from './api';

export default function AccountDeletionPanel({token,run,busy,onDeleted}) {
  const {s}=useTheme();
  const [password,setPassword]=useState('');
  const [code,setCode]=useState('');
  const [preview,setPreview]=useState(null);
  const [confirmation,setConfirmation]=useState('');
  function action(label,handler,disabled=false){return <Button label={label} style={s.link} disabled={busy||disabled}
    onPress={()=>run(handler)}><Text style={s.linkText}>{label}</Text></Button>;}
  return <>
    <Text style={s.heading}>Delete local account data</Text>
    <Text style={s.warning}>This permanently removes this account and its records from the local backend and signs out its devices. Downloaded exports, saved backups, phone SMS and external sign-in accounts are separate.</Text>
    <Text style={s.field}>Verify this session before reviewing deletion</Text>
    <TextInput accessibilityLabel="Current password for deletion" secureTextEntry style={s.input}
      value={password} onChangeText={setPassword} placeholder="Current password"/>
    {action('Verify password for deletion',async()=>{await request('security/reauth',token,{password});setPassword('');},!password)}
    <TextInput accessibilityLabel="Authenticator code for deletion" style={s.input}
      value={code} onChangeText={setCode} placeholder="Authenticator or recovery code"/>
    {action('Verify authenticator for deletion',async()=>{await request('security/totp/verify',token,{code:code.trim()});setCode('');},!code.trim())}
    {action('Review what will be deleted',async()=>{
      setPreview(await request('privacy/deletion/preview',token,{}));setConfirmation('');
    })}
    {preview && <View style={s.item}>
      <Text style={s.title}>Deletion impact · {preview.email||'phone account'}</Text>
      {Object.entries(preview.counts).filter(([,count])=>count>0).map(([section,count])=><Text key={section} style={s.muted}>{section} · {count}</Text>)}
      <Text style={s.muted}>Active sessions to revoke · {preview.activeSessions}</Text>
      {preview.linkedIdentity && <Text style={s.warning}>Your external Google or Supabase identity will remain active outside this local app.</Text>}
      <Text style={s.warning}>{preview.message}</Text>
      <Text style={s.field}>Type {preview.confirmationText} to confirm</Text>
      <TextInput accessibilityLabel="Deletion confirmation" style={s.input} value={confirmation}
        onChangeText={setConfirmation} placeholder={preview.confirmationText}/>
      {action('Permanently delete local account data',async()=>{
        await request('privacy/deletion/confirm',token,{previewToken:preview.previewToken,confirmation});
        setPreview(null);setConfirmation('');await onDeleted();
      },confirmation!==preview.confirmationText)}
    </View>}
  </>;
}
