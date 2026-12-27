import React,{useState,useEffect} from 'react';
import {View, Switch} from 'react-native';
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
