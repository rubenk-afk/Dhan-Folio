import React,{useState,useEffect} from 'react';
import {View, Switch, Platform, Share} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {Button,s,row,} from './ui';
import {decimal} from './money';
import {request} from './api';
import * as vault from './vault';

function Action({label,onPress,disabled=false}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <Button label={label} onPress={onPress} disabled={disabled} style={s.link}><Text style={s.linkText}>{label}</Text></Button>;
}
function Input({label,value,set,numeric}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label} style={s.input} value={value}
    maxLength={numeric?20:100} keyboardType={numeric?'decimal-pad':'default'} onChangeText={set}/></>;
}
export default function ProfileForm({profile,token,finish,run,busy,back}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const setup=!profile.onboarded;
  const [name,setName]=useState(profile.name);
  const [currency,setCurrency]=useState(profile.currency);
  const [mode,setMode]=useState(profile.reimbursementMode);
  const [hidden,setHidden]=useState(profile.hideBalances);
  const [bank,setBank]=useState('Bank');
  const [opening,setOpening]=useState('0.00');
  const [cash,setCash]=useState('0.00');
  const [devices,setDevices]=useState([]);
  const [authenticator,setAuthenticator]=useState(null);
  const [authPassword,setAuthPassword]=useState('');
  const [authCode,setAuthCode]=useState('');
  const [authSetup,setAuthSetup]=useState(null);
  const [recovery,setRecovery]=useState([]);
  const [events,setEvents]=useState([]);
  const [backupPassphrase,setBackupPassphrase]=useState('');
  const [backupText,setBackupText]=useState('');
  const [backupPreview,setBackupPreview]=useState(null);
  const [backupName,setBackupName]=useState('');
  const [locked,setLocked]=useState(false);
  useEffect(()=>{if(!setup) vault.locked().then(setLocked);},[setup]);
  async function save(){
    if(!name.trim()) throw Error('Enter a display name.');
    const preferences={name:name.trim(),hideBalances:hidden,reimbursementMode:mode};
    if(setup && (!bank.trim() || !decimal(opening,true) || !decimal(cash,true))) throw Error('Enter a bank name and valid opening balances.');
    const next=setup?await request('profile/onboarding',token,{preferences,currency,bankName:bank.trim(),
      bankBalance:decimal(opening,true),cashBalance:decimal(cash,true)}):await request('profile/preferences',token,preferences,'PATCH');
    await finish(next);
  }
  return <><Text style={s.heading}>{setup?'Set up your ledger':'Your profile'}</Text><Text style={s.muted}>{profile.email}</Text>
    <Input label="Display name" value={name} set={setName}/>
    <Text style={s.field}>Ledger currency · {currency}</Text>
    {setup && <><Text style={s.muted}>Choose once. Every account in this ledger uses this currency.</Text>
      <View style={[row,{flexWrap:'wrap'}]}>{['INR','USD','EUR','GBP','AED'].map(c=><Action key={c} label={c} onPress={()=>setCurrency(c)}/>)}</View>
      <Input label="Bank account name" value={bank} set={setBank}/>
      <Input label={'Opening bank balance · '+currency} value={opening} set={setOpening} numeric/>
      <Input label={'Opening cash balance · '+currency} value={cash} set={setCash} numeric/></>}
    <Text style={s.field}>Reimbursement preference</Text>
    {[['CASH_BASED','Track full payment'],['PERSONAL_SHARE','Track my share']].map(([id,label])=>
      <Action key={id} label={(id===mode?'✓ ':'')+label} onPress={()=>setMode(id)}/>)}
    <View style={row}><Text style={[s.field,{flex:1}]}>Hide amounts when opening the ledger</Text>
      <Switch accessibilityLabel="Hide amounts by default" value={hidden} onValueChange={setHidden}/></View>
    <Button label="Save profile" disabled={busy} onPress={()=>run(save)} style={s.primary}>
      <Text style={s.primaryText}>{setup?'Create my ledger':'Save changes'}</Text></Button>
    {!setup && <><Action label="Back" onPress={back}/>
      <Text style={s.heading}>Authenticator and security</Text>
      <Text style={s.muted}>When enabled, the authenticator protects new sign-ins and sensitive account changes.</Text>
      <Action label="Load security status" onPress={()=>run(async()=>{
        setAuthenticator(await request('security/totp',token));
        setEvents(await request('security/events',token));
      })}/>
      {authenticator && <>
        <Text style={s.field}>Authenticator · {authenticator.enabled?'On':authenticator.pending?'Setup pending':'Off'}</Text>
        {!authenticator.enabled && <>
          <Text style={s.muted}>Verify your password, then add the manual key to an authenticator app.</Text>
          <TextInput accessibilityLabel="Current password for authenticator" secureTextEntry style={s.input} value={authPassword} onChangeText={setAuthPassword}/>
          <Action label="Verify password" onPress={()=>run(async()=>{
            await request('security/reauth',token,{password:authPassword});setAuthPassword('');
          })}/>
          <Action label="Start authenticator setup" onPress={()=>run(async()=>{
            setAuthSetup(await request('security/totp/start',token,{}));setRecovery([]);
          })}/>
          {authSetup && <><Text style={s.field}>Manual setup key</Text><Text selectable style={s.muted}>{authSetup.secret}</Text>
            <Text style={s.muted}>Keep this key private. It is shown only during setup.</Text></>}
        </>}
        {(authenticator.enabled || authSetup) && <>
          <TextInput accessibilityLabel="Authenticator or recovery code" style={s.input} value={authCode} onChangeText={setAuthCode} placeholder="Six-digit code or recovery code"/>
          {authenticator.enabled ? <Action label="Verify code for account changes" onPress={()=>run(async()=>{
            await request('security/totp/verify',token,{code:authCode.trim()});setAuthCode('');
          })}/> : <Action label="Finish authenticator setup" onPress={()=>run(async()=>{
            const result=await request('security/totp/confirm',token,{code:authCode.trim()});
            setRecovery(result.recoveryCodes);setAuthCode('');setAuthSetup(null);
            setAuthenticator(await request('security/totp',token));
          })}/>}
          {authenticator.enabled && <Action label="Disable authenticator after verifying a code" onPress={()=>run(async()=>{
            await request('security/totp',token,null,'DELETE');setAuthenticator(await request('security/totp',token));setRecovery([]);
          })}/>}
        </>}
        {recovery.length>0 && <View style={s.item}><Text style={s.title}>Save these recovery codes now</Text>
          <Text style={s.muted}>Each code works once. They cannot be displayed again.</Text>
          {recovery.map(c=><Text key={c} selectable style={s.muted}>{c}</Text>)}
          <Action label="I saved the codes" onPress={()=>setRecovery([])}/></View>}
        {events.length>0 && <><Text style={s.field}>Recent security activity</Text>{events.slice(0,10).map((e,i)=><Text key={i} style={s.muted}>{e.kind.replaceAll('_',' ').toLowerCase()} · {new Date(e.createdAt).toLocaleString()}</Text>)}</>}
      </>}
      <Text style={s.field}>Your data</Text>
      <Text style={s.muted}>Your export contains financial history and receipt images. Verify your password or authenticator code above, then save the file privately.</Text>
      <Action label={Platform.OS==='web'?'Download my data':'Share my data export'} onPress={()=>run(async()=>{
        const data=await request('privacy/export',token);
        const content=JSON.stringify(data,null,2);
        if(Platform.OS!=='web'){
          if(content.length>2_000_000)throw Error('This export is too large for phone sharing. Download it from the web preview.');
          await Share.share({message:content,title:'Dhan Folio data export'});return;
        }
        const url=URL.createObjectURL(new Blob([content],{type:'application/json;charset=utf-8'}));
        const a=document.createElement('a');a.href=url;a.download='Dhan-Folio-export-'+new Date().toISOString().slice(0,10)+'.json';
        document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
      })}/>
      <Text style={s.field}>Encrypted backup · preview only</Text>
      <Text style={s.muted}>Choose a passphrase of at least 12 characters. Keep both the passphrase and backup file safe. The passphrase cannot be recovered. Restoring data is not available yet.</Text>
      <TextInput accessibilityLabel="Backup passphrase" secureTextEntry style={s.input} value={backupPassphrase}
        onChangeText={setBackupPassphrase} maxLength={200} placeholder="Backup passphrase"/>
      <Action label={Platform.OS==='web'?'Download encrypted backup':'Share encrypted backup'} disabled={busy||backupPassphrase.length<12}
        onPress={()=>run(async()=>{
          const encrypted=await request('privacy/backup',token,{passphrase:backupPassphrase});
          const content=JSON.stringify(encrypted);
          if(Platform.OS!=='web'){
            if(content.length>2_000_000)throw Error('This backup is too large for phone sharing. Download it from the web preview.');
            await Share.share({message:content,title:'Dhan Folio encrypted backup'});
          }else{
            const url=URL.createObjectURL(new Blob([content],{type:'application/json;charset=utf-8'}));
            const a=document.createElement('a');a.href=url;a.download='Dhan-Folio-backup-'+new Date().toISOString().slice(0,10)+'.json';
            document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
          }
          setBackupPassphrase('');
        })}/>
      {Platform.OS==='web' ? <Action label={backupName?'Selected '+backupName:'Choose backup file for preview'} onPress={()=>{
        const input=document.createElement('input');input.type='file';input.accept='.json,application/json';
        input.onchange=()=>{const file=input.files?.[0];if(file)run(async()=>{
          if(file.size>40_000_000)throw Error('Choose a backup file smaller than 40 MB.');
          setBackupText(await file.text());setBackupName(file.name);setBackupPreview(null);
        });};input.click();
      }}/> : <><Text style={s.muted}>On this phone, paste encrypted backup JSON for a small-file preview. Use the web preview for larger files.</Text>
        <TextInput accessibilityLabel="Encrypted backup JSON" multiline style={[s.input,{minHeight:96}]} value={backupText}
          onChangeText={value=>{setBackupText(value);setBackupPreview(null);}} maxLength={2_000_000}/></>}
      <Action label="Check backup and show restore preview" disabled={busy||!backupText||backupPassphrase.length<12}
        onPress={()=>run(async()=>{
          let backup;try{backup=JSON.parse(backupText);}catch{throw Error('The backup file is not valid JSON.');}
          const preview=await request('privacy/backup/preview',token,{passphrase:backupPassphrase,backup});
          setBackupPreview(preview);setBackupPassphrase('');setBackupText('');setBackupName('');
        })}/>
      {backupPreview && <View style={s.item}><Text style={s.title}>Backup preview · {backupPreview.sourceEmail}</Text>
        <Text style={s.muted}>Created {new Date(backupPreview.exportedAt).toLocaleString()}</Text>
        {Object.entries(backupPreview.counts).filter(([,count])=>count>0).map(([section,count])=><Text key={section} style={s.muted}>{section} · {count}</Text>)}
        <Text style={s.warning}>{backupPreview.message}</Text></View>}
      {vault.client!=='web' && <Action label={locked?'Disable biometric unlock':'Enable biometric unlock'} onPress={()=>run(async()=>{
        await vault.toggle(!locked);setLocked(!locked);
      })}/>}
      <Action label="Show signed-in devices" onPress={()=>run(async()=>setDevices(await request('profile/sessions',token)))}/>
      {devices.map(d=><View key={d.id} style={s.item}><Text style={s.title}>{d.deviceLabel}{d.current?' · This device':''}</Text>
        <Text style={s.muted}>Last used {new Date(d.lastUsedAt).toLocaleString()}</Text>
        {!d.current && <Action label="Sign out device" onPress={()=>run(async()=>{
          await request('profile/sessions/'+d.id,token,null,'DELETE');setDevices(await request('profile/sessions',token));
        })}/>}</View>)}</>}
  </>;
}
