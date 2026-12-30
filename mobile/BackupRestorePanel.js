import React,{useState} from 'react';
import {View,Platform,Share} from 'react-native';
import {Text,TextInput,Button,useTheme} from './ui';
import {request} from './api';
import * as DocumentPicker from 'expo-document-picker';
import {File} from 'expo-file-system';
import {readPickedBackup} from './backupFile';

export default function BackupRestorePanel({token,run,busy,onRestored}) {
  const {s}=useTheme();
  const [passphrase,setPassphrase]=useState('');
  const [encrypted,setEncrypted]=useState('');
  const [name,setName]=useState('');
  const [preview,setPreview]=useState(null);
  const [confirmation,setConfirmation]=useState('');
  const [password,setPassword]=useState('');
  const [code,setCode]=useState('');
  function action(label,handler,disabled=false){return <Button label={label} onPress={()=>run(handler)} disabled={disabled||busy} style={s.link}>
    <Text style={s.linkText}>{label}</Text></Button>;}
  function download(content){
    const url=URL.createObjectURL(new Blob([content],{type:'application/json;charset=utf-8'}));
    const a=document.createElement('a');a.href=url;a.download='Dhan-Folio-backup-'+new Date().toISOString().slice(0,10)+'.json';
    document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
  }
  function parsed(){try{return JSON.parse(encrypted);}catch{throw Error('The backup file is not valid JSON.');}}
  async function chooseNativeBackup(){
    const picked=await DocumentPicker.getDocumentAsync({type:'*/*',multiple:false,copyToCacheDirectory:true,base64:false});
    if(picked.canceled)return;
    setEncrypted('');setName('');setPreview(null);setConfirmation('');
    const selected=await readPickedBackup(picked,{NativeFile:File});
    setEncrypted(selected.text);setName(selected.name);
  }
  return <>
    <Text style={s.heading}>Encrypted backup and restore</Text>
    <Text style={s.muted}>Keep the backup and passphrase separately. Restore works only for a fresh, empty ledger when every populated section is supported. It never merges into existing entries.</Text>
    <Text style={s.field}>Verify this session before creating or restoring a backup</Text>
    <TextInput accessibilityLabel="Current password for backup" secureTextEntry style={s.input} value={password} onChangeText={setPassword} placeholder="Current password"/>
    {action('Verify password',async()=>{await request('security/reauth',token,{password});setPassword('');},!password)}
    <TextInput accessibilityLabel="Authenticator or recovery code for backup" style={s.input} value={code} onChangeText={setCode} placeholder="Authenticator or recovery code"/>
    {action('Verify authenticator code',async()=>{await request('security/totp/verify',token,{code:code.trim()});setCode('');},!code.trim())}
    <Text style={s.field}>Backup passphrase · at least 12 characters</Text>
    <TextInput accessibilityLabel="Backup passphrase" secureTextEntry style={s.input} value={passphrase}
      onChangeText={setPassphrase} maxLength={200} placeholder="Backup passphrase"/>
    {action(Platform.OS==='web'?'Download encrypted backup':'Share encrypted backup',async()=>{
      const backup=await request('privacy/backup',token,{passphrase});const content=JSON.stringify(backup);
      if(Platform.OS==='web')download(content);
      else {if(content.length>2_000_000)throw Error('This backup is too large for phone sharing. Download it from the web preview.');
        await Share.share({message:content,title:'Dhan Folio encrypted backup'});}
      setPassphrase('');
    },passphrase.length<12)}
    {Platform.OS==='web'?action(name?'Selected '+name:'Choose encrypted backup file',async()=>{
      const input=document.createElement('input');input.type='file';input.accept='.json,application/json';
      input.onchange=()=>{const file=input.files?.[0];if(file)run(async()=>{
        if(file.size>40_000_000)throw Error('Choose a backup file smaller than 40 MB.');
        setEncrypted(await file.text());setName(file.name);setPreview(null);setConfirmation('');
      });};input.click();
    }):<>{action('Choose encrypted backup file',chooseNativeBackup)}
      {!!name&&<><Text style={s.muted}>Selected backup · {name}. No data has been restored.</Text>
        {action('Clear selected backup',()=>{setEncrypted('');setName('');setPreview(null);setConfirmation('');})}</>}
      <Text style={s.muted}>Choose a local encrypted backup JSON file up to 40 MB, or paste JSON under 2 MB. File selection does not restore data.</Text>
      {!name&&<TextInput accessibilityLabel="Encrypted backup JSON" multiline style={[s.input,{minHeight:96}]} value={encrypted}
        onChangeText={value=>{setEncrypted(value);setPreview(null);setConfirmation('');}} maxLength={2_000_000}/>}</>}
    {action('Check backup and show restore preview',async()=>{
      const result=await request('privacy/backup/preview',token,{passphrase,backup:parsed()});
      setPreview(result);setPassphrase('');setConfirmation('');
    },!encrypted||passphrase.length<12)}
    {preview && <View style={s.item}><Text style={s.title}>Backup preview · {preview.sourceEmail}</Text>
      <Text style={s.muted}>Created {new Date(preview.exportedAt).toLocaleString()}</Text>
      {Object.entries(preview.counts).filter(([,count])=>count>0).map(([section,count])=><Text key={section} style={s.muted}>{section} · {count}</Text>)}
      <Text style={s.warning}>{preview.message}</Text>
      {preview.restoreAvailable && <>
        <Text style={s.muted}>Verify this session again if needed. Reenter the backup passphrase and type RESTORE MY EMPTY LEDGER to confirm.</Text>
        <TextInput accessibilityLabel="Restore confirmation" style={s.input} value={confirmation}
          onChangeText={setConfirmation} placeholder="RESTORE MY EMPTY LEDGER"/>
        {action('Restore reviewed backup',async()=>{
          await request('privacy/backup/restore',token,{passphrase,backup:parsed(),restoreToken:preview.restoreToken,confirmation});
          setEncrypted('');setName('');setPreview(null);setPassphrase('');setConfirmation('');
          await onRestored();
        },confirmation!=='RESTORE MY EMPTY LEDGER'||passphrase.length<12)}
      </>}
    </View>}
  </>;
}
