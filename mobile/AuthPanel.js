import React, {useEffect, useRef, useState} from 'react';
import {View, Linking, Platform, StyleSheet} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import Feather from '@expo/vector-icons/Feather';
import {Button, s, row, spread, cream, ink, green, muted,} from './ui';
import * as api from './api';
import AppearanceSettings from './AppearanceSettings';

const fourth=['4','5','6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
const lab = process.env.EXPO_PUBLIC_HOSTED !== 'true' && (fourth || process.env.EXPO_PUBLIC_LESSON === '3');
const legacyLesson = process.env.EXPO_PUBLIC_LESSON === '2';
const modes = {
  recover:['Reset password','Enter your email and choose a new password. Confirm the change with your email code.','Send recovery code'],
  signup:['Create your account','Choose a password, then confirm your email with a six-digit code.','Send verification code'],
  password:['Welcome back','Sign in with your verified Supabase email and password.','Sign in'],
  otp:['Sign in by email','We’ll send a code if your email is registered.','Send sign-in code'],
  legacy:['PennyPilot sign-in',legacyLesson?'Use the temporary password printed in Terminal.':'Use your original PennyPilot email and password.','Sign in']
};

function Field({label, ...props}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <>
    <Text style={s.field}>{label}</Text>
    <TextInput style={s.input} accessibilityLabel={label} placeholderTextColor={muted}
      autoCorrect={false} autoCapitalize="none" {...props}/>
  </>;
}

function Switch({title, action, disabled}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <Button label={title} style={s.link} onPress={action} disabled={disabled}>
    <Text style={s.linkText}>{title}</Text>
  </Button>;
}

export function CodeForm({email,submit,resend,cancel,busy,error,linking=false}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [code,setCode] = useState('');
  const [remaining,setRemaining] = useState(30);
  const [sent,setSent] = useState(false);
  useEffect(()=>{
    if (!remaining) return;
    const timer=setTimeout(()=>setRemaining(value=>value-1),1000);
    return ()=>clearTimeout(timer);
  },[remaining]);

  async function again() {
    setSent(false);
    if (await resend()) {
      setCode(''); setRemaining(30); setSent(true);
    }
  }
  return <>
    <View style={[s.card,{paddingTop:24}]}>
      <Feather name="mail" size={25} color={onCard}/>
      <Text style={[s.heading,{color:onCard,marginTop:16}]}>{linking?'Link your account':'Check your email'}</Text>
      <Text style={[s.balanceLabel,{lineHeight:21}]}>Enter the latest six-digit code for {email}.</Text>
    </View>
    {lab && <View style={[local.hint,{backgroundColor:palette.transferBackground}]}>
      <Text style={s.title}>Local test inbox</Text>
      <Text style={s.muted}>Mailpit catches all lesson emails on this Mac. Codes expire in 10 minutes.</Text>
      {Platform.OS==='web' ? <Switch title="Open Mailpit" action={()=>Linking.openURL('http://127.0.0.1:8025')}/> :
        <Text style={s.linkText}>On your Mac, open http://127.0.0.1:8025</Text>}
    </View>}
    <Text style={s.field}>Verification code</Text>
    <TextInput accessibilityLabel="Verification code" style={[s.input,local.code,{color:ink}]} keyboardType="number-pad"
      autoComplete="one-time-code" value={code} placeholder="000000" placeholderTextColor="#a39687"
      editable={!busy} onChangeText={value=>setCode(value.replace(/[^0-9]/g,'').slice(0,6))}/>
    {!!error && <Text accessibilityRole="alert" style={s.warning}>{error}</Text>}
    {sent && !error && <Text style={{color:green,marginTop:10}}>Request sent. Check the latest email.</Text>}
    <Button label={linking?'Confirm link':'Verify code'} style={s.primary} disabled={busy||code.length!==6}
      onPress={()=>submit(code)}><Text style={s.primaryText}>{busy?'Please wait…':linking?'Confirm link':'Verify code'}</Text>
    </Button>
    <View style={spread}>
      <Switch title={linking?'Cancel':'Back'} disabled={busy} action={cancel}/>
      <Switch title={remaining?'Resend in '+remaining+'s':'Resend code'} disabled={busy||remaining>0} action={again}/>
    </View>
  </>;
}

export default function AuthPanel({practice,complete,notice}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [mode,setMode] = useState(legacyLesson?'legacy':'signup');
  const [email,setEmail] = useState(legacyLesson?'student@example.invalid':'');
  const [name,setName] = useState('');
  const [password,setPassword] = useState('');
  const [checking,setChecking] = useState(false);
  const [mfaToken,setMfaToken] = useState('');
  const [mfaCode,setMfaCode] = useState('');
  const [mfaLegacyEmail,setMfaLegacyEmail] = useState('');
  const [error,setError] = useState(notice);
  const [busy,setBusy] = useState(false);
  const lock=useRef(false);
  const [heading,detail,cta]=modes[mode];

  function change(next) {
    setChecking(false); setMfaToken(''); setMfaCode(''); setMode(next); setPassword(''); setError('');
  }
  async function authenticated(session,legacyEmail='') {
    if(session.requiresAuthenticator){setMfaToken(session.mfaToken);setMfaLegacyEmail(legacyEmail);setChecking(false);return;}
    return complete(session,legacyEmail);
  }
  async function run(action) {
    if (lock.current) return false;
    lock.current=true; setBusy(true); setError('');
    try {await action(); return true;}
    catch (e) {setError(e.message); return false;}
    finally {lock.current=false;setBusy(false);}
  }
  async function submit() {
    const address=email.trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address)) throw new Error('Enter a valid email address.');
    if(mode==='recover'){
      if(password.length<8) throw Error('Choose at least eight characters.');
      await api.request('auth/supabase/recover',null,{email:address});setChecking(true);return;
    }
    if (mode==='signup') {
      if (!name.trim() || password.length<8 || !password.trim()) throw new Error('Enter a name and a password of at least 8 characters.');
      await api.signup(name,address,password);
    } else if (mode==='otp') {
      await api.sendOtp(address);
    } else {
      const session = await (mode==='legacy'?api.login:api.signIn)(address,password);
      setPassword('');
      if(session.requiresCode){setChecking(true);return;}
      return authenticated(session,mode==='legacy' && !legacyLesson ? address : '');
    }
    setEmail(address); setPassword(''); setChecking(true);
  }

  if(mfaToken) return <>
    <Text style={s.heading}>Verify your authenticator</Text>
    <Text style={s.muted}>Enter the current six-digit code or one unused recovery code. No account session is opened until this succeeds.</Text>
    <Field label="Authenticator or recovery code" value={mfaCode} onChangeText={setMfaCode}
      editable={!busy} maxLength={32} autoComplete="one-time-code" secureTextEntry/>
    {!!error && <Text accessibilityRole="alert" style={s.warning}>{error}</Text>}
    <Button label="Complete sign-in" style={s.primary} disabled={busy||!(mfaCode.length===6||mfaCode.length===32)}
      onPress={()=>run(async()=>{await complete(await api.completeMfa(mfaToken,mfaCode),mfaLegacyEmail);setMfaToken('');setMfaCode('');})}>
      <Text style={s.primaryText}>{busy?'Please wait…':'Complete sign-in'}</Text></Button>
    <Switch title="Cancel sign-in" disabled={busy} action={()=>change(mode)}/>
  </>;

  if (checking) return <CodeForm {...{email,busy,error}} cancel={()=>change(mode)}
    submit={code=>run(async()=>{if(mode==='recover'){await api.request('auth/supabase/reset',null,{email:email.trim(),code,password});change('password');setError('Password updated. Sign in again.');return;}await authenticated(await api.verify(email,code),'');})}
    resend={()=>run(()=>mode==='recover'?api.request('auth/supabase/recover',null,{email:email.trim()}):mode==='signup'?api.resend(email):api.sendOtp(email))}/>;

  return <>
    <View style={[s.card,{paddingTop:23}]}>
      <View style={[row,{gap:7}]}>
        <Feather name="shield" size={16} color="#ebd6c2"/>
        <Text style={s.balanceLabel}>{legacyLesson?'Lesson 2   /   Connected accounts':process.env.EXPO_PUBLIC_LESSON==='11'?'Lesson 11   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='10'?'Lesson 10   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='9'?'Lesson 9   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='8'?'Lesson 8   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='7'?'Lesson 7   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='6'?'Lesson 6   /   Your ledger':process.env.EXPO_PUBLIC_LESSON==='5'?'Lesson 5   /   Your ledger':fourth?'Lesson 4   /   Your ledger':lab?'Lesson 3   /   Email verification':'Dhan Folio'}</Text>
      </View>
      <Text style={[s.heading,{color:onCard,marginTop:20}]}>{heading}</Text>
      <Text style={[s.balanceLabel,{lineHeight:21}]}>{detail}</Text>
    </View>
    {lab && <Text style={s.muted}>Use a fictional email and a temporary password. All emails stay in the local test inbox.</Text>}
    {mode==='signup' && <Field label="Name" value={name} onChangeText={setName} editable={!busy}
      maxLength={100} placeholder="Your name" autoCapitalize="words"/>}
    <Field label="Email" value={email} onChangeText={setEmail} editable={!busy} maxLength={254}
      keyboardType="email-address" placeholder={lab?'learner@example.invalid':'you@example.com'}/>
    {mode!=='otp' && <Field label="Password" value={password} editable={!busy} maxLength={72}
      secureTextEntry placeholder={mode==='signup'?'At least 8 characters':'Your password'}
      autoComplete={mode==='signup'?'new-password':'current-password'} onChangeText={setPassword}/>}
    {!!error && <Text accessibilityRole="alert" style={s.warning}>{error}</Text>}
    <Button label={cta} style={s.primary} disabled={busy||!email.trim()||(mode!=='otp'&&!password)}
      onPress={()=>run(submit)}><Text style={s.primaryText}>{busy?'Please wait…':cta}</Text></Button>
    <View style={{alignItems:'center',marginTop:8}}>
      {!legacyLesson && <>
        {fourth && mode!=='recover' && <Switch title="Forgot password" action={()=>change('recover')} disabled={busy}/>}
        {mode!=='password' && <Switch title="Sign in with password" action={()=>change('password')} disabled={busy}/>}
        {mode!=='otp' && <Switch title="Sign in with email code" action={()=>change('otp')} disabled={busy}/>}
        {mode!=='signup' && <Switch title="Create account" action={()=>change('signup')} disabled={busy}/>}
        {mode!=='legacy' && !lab && <Switch title="Original PennyPilot login" action={()=>change('legacy')} disabled={busy}/>}
      </>}
      <AppearanceSettings/>
      <Switch title="Open practice ledger offline" action={practice} disabled={busy}/>
    </View>
  </>;
}

const local=StyleSheet.create({
  code:{letterSpacing:7,fontSize:26,textAlign:'center',color:ink,fontVariant:['tabular-nums']},
  hint:{paddingHorizontal:16,paddingTop:14,borderRadius:16,backgroundColor:'#eee8d9',gap:5}
});
