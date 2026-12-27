import React, { useState, useEffect } from 'react';
import {View, Platform, ScrollView, StyleSheet, KeyboardAvoidingView} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import Feather from '@expo/vector-icons/Feather';
import { parseAmount, summarize } from './ledger';
import { useBook } from './useBook';

import Connected from './Connected';
import AppearanceSettings from './AppearanceSettings';
import {AppearanceProvider} from './ui';
import {prepareOfflineShell} from './offlineShell';
import TabBar from './TabBar';
import { ink, muted, cream, green, row, spread, Button, s ,} from './ui';

const icons = {INCOME:'arrow-down-left', EXPENSE:'arrow-up-right', TRANSFER:'repeat'};
const labels = {INCOME:'Income', EXPENSE:'Expense', TRANSFER:'Transfer'};
const units = {INR:'Indian rupee',USD:'US dollar',EUR:'Euro',GBP:'British pound',AED:'UAE dirham'};
const symbols = {INR:'₹',USD:'$',EUR:'€',GBP:'£',AED:'AED '};
function Dashboard({connect}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const {book, status, sync, select, save} = useBook();
  const {currency,entries,enabled} = book;
  const [screen, show] = useState('Home');
  const [tab,setTab] = useState('Home');
  const [hidden, hide] = useState(false);
  const [draft, setDraft] = useState(null);
  const [filter, setFilter] = useState('');
  const [error, setError] = useState('');
  const totals = summarize(entries,currency);
  const amount = parseAmount(draft?.value || '');
  const negative = draft && amount && summarize(
    [...entries.filter(e => e.id !== draft.id), {...draft,amount}],currency).bank < 0;
  const money = (value,mask=true) => {
    if (mask && hidden) return '••••••';
    return (value < 0 ? '−' : '') + symbols[currency] +
      (Math.abs(value)/100).toLocaleString(currency === 'INR' ? 'en-IN' : 'en-US',
        {minimumFractionDigits:2,maximumFractionDigits:2});
  };
  const home = screen === 'Home';
  const removed = screen === 'Trash';
  const visible = entries.filter(e => e.currency===currency && e.removed===removed &&
    (home || e.title.toLowerCase().includes(filter.toLowerCase())));
  function navigate(page) { setError(''); setFilter(''); show(page); }
  function chooseTab(next) {
    setTab(next);setDraft(null);setError('');
    show(next==='Activity'?'Activity':'Home');
  }
  function edit(entry) {
    setDraft({...entry, currency, removed:false, title:entry.title || '',
      value:entry.amount ? (entry.amount/100).toFixed(2) : ''});
    setError('');
  }
  function submit() {
    if (!amount || !draft.title.trim()) return setError('Enter a name and a positive amount with up to two decimal places.');
    const {value,...item} = draft;
    save({...item, title:item.title.trim(), amount, removed:false});
    setDraft(null);
  }
  const page = draft ? 'Entry' : screen;
  return <SafeAreaView style={{flex:1,backgroundColor:cream}}>
    <StatusBar style={appearanceMode==='dark'?'light':'dark'}/>
    <KeyboardAvoidingView style={{flex:1}} behavior={Platform.OS==='ios'?'padding':undefined}>
    <View pointerEvents="none" style={StyleSheet.absoluteFill}>
      {Array.from({length:40},(_,i)=><View key={i} style={{position:'absolute',top:i*25,width:'100%',height:1,backgroundColor:palette.grid}}/>)}
      {Array.from({length:22},(_,i)=><View key={i} style={{position:'absolute',left:(i-10)*25,marginLeft:'50%',width:1,height:'100%',backgroundColor:palette.grid}}/>)}
    </View>
    <ScrollView contentContainerStyle={s.main} keyboardShouldPersistTaps="handled" key={page}>
    <View style={spread}>
      {page === 'Home' ? <View style={[row,{gap:10}]}>
        <Text style={s.logo}>DF</Text><Text style={s.brand}>Dhan Folio</Text>
      </View> : <Button label="Back" style={[row,{gap:6,minHeight:44}]} onPress={()=>draft ? setDraft(null) : navigate('Home')}>
        <Feather name="arrow-left" size={20} color={ink}/><Text style={s.title}>Back</Text>
      </Button>}
      {process.env.EXPO_PUBLIC_PRACTICE_SYNC !== 'true' ?
        <Button label="Sign in" style={[row,s.link,{gap:6}]} onPress={connect}>
          <Text style={s.linkText}>Sign in</Text><Feather name="log-in" size={16} color={ink}/>
        </Button> :
      <Button label="Sync now" style={[row,{gap:6,minHeight:44}]} onPress={sync}>
        <Feather name={status==='Synced'?'check-circle':'refresh-cw'} size={14} color={status==='Synced'?green:muted}/>
        <Text style={s.muted}>{status}</Text>
      </Button>}
    </View>

    {!draft && screen==='Home' && tab==='Pay' ? <>
      <Text style={s.heading}>Pay and review</Text>
      <Text style={s.muted}>Sign in to review UPI payments. You can record a practice transfer here.</Text>
      <Button label="Practice transfer" style={s.primary} onPress={()=>edit({kind:'TRANSFER'})}>
        <Text style={s.primaryText}>Practice transfer</Text></Button>
      <Button label="Sign in" style={s.link} onPress={connect}><Text style={s.linkText}>Sign in</Text></Button>
    </> : !draft && screen==='Home' && tab==='Insights' ? <>
      <Text style={s.heading}>Insights</Text>
      <Text style={s.muted}>Practice ledger totals for {currency}. Sign in for monthly reports and budgets.</Text>
      <Text style={s.field}>Income {money(totals.income)}</Text>
      <Text style={s.field}>Spent {money(totals.spent)}</Text>
      <Button label="Sign in" style={s.link} onPress={connect}><Text style={s.linkText}>Sign in for reports</Text></Button>
    </> : !draft && screen==='Home' && tab==='Profile' ? <>
      <Text style={s.heading}>Settings</Text>
      <AppearanceSettings/>
      <Text style={s.muted}>Choose a currency for the practice ledger or sign in to manage your account.</Text>
      <Button label="Choose currencies" style={s.primary} onPress={()=>navigate('Currencies')}>
        <Text style={s.primaryText}>Choose currencies</Text></Button>
      <Button label="Sign in" style={s.link} onPress={connect}><Text style={s.linkText}>Sign in</Text></Button>
    </> : draft ? <>
      <Text style={s.heading}>{draft.id?'Edit':'Add'} {labels[draft.kind].toLowerCase()}</Text>
      <Text style={s.muted}>{draft.kind==='TRANSFER'?'Bank → Cash':draft.kind==='INCOME'?'Deposit to bank':'Spend from bank'}</Text>
      <Text style={s.field}>Amount · {currency}</Text>
      <TextInput accessibilityLabel="Amount" keyboardType="decimal-pad" style={[s.input,{fontSize:27}]}
        placeholder="0.00" placeholderTextColor={muted} value={draft.value} maxLength={12}
        onChangeText={value=>setDraft({...draft,value})}/>
      <Text style={s.field}>Name</Text>
      <TextInput accessibilityLabel="Name" style={s.input} maxLength={80} placeholder="What was this for?"
        placeholderTextColor={muted} value={draft.title} onChangeText={title=>setDraft({...draft,title})}/>
      {!!negative && <Text style={s.warning}>Your recorded bank balance will be negative. You can still save this entry.</Text>}
      {!!error && <Text style={s.warning}>{error}</Text>}
      <Button label="Save entry" style={s.primary} onPress={()=>submit()}><Text style={s.primaryText}>Save entry</Text></Button>
      {draft.id && <Button label="Move to trash" style={s.secondary} onPress={()=>{
        save({...entries.find(e=>e.id===draft.id),removed:true}); setDraft(null);
      }}><Text style={{color:palette.danger}}>Move to trash</Text></Button>}
    </> : screen==='Currencies' ? <>
      <Text style={s.heading}>Currencies</Text>
      <Text style={s.muted}>Enable a currency, then tap its name to view that balance. Each currency has its own bank and cash totals.</Text>
      {Object.entries(units).map(([code,name])=>{
        const active = enabled.includes(code);
        return <View key={code} style={[spread,s.item]}>
          <Button label={'View '+code} disabled={!active} style={{flex:1,paddingVertical:8}}
            onPress={()=>{select(code,enabled);navigate('Home');}}>
            <Text style={s.title}>{code} {currency===code?' · Viewing':''}</Text>
            <Text style={s.muted}>{name}</Text>
          </Button>
          <Button label={(active?'Disable ':'Enable ')+code} disabled={enabled.length===1 && active}
            style={s.mini} onPress={()=>{
              const next = active?enabled.filter(c=>c!==code):[...enabled,code];
              select(next.includes(currency)?currency:next[0],next);
            }}><Feather name={active?'check-square':'square'} size={22} color={active?green:muted}/></Button>
        </View>;
      })}
    </> : <>
      {home ? <>
        <View style={[spread,{marginTop:10}]}>
          <Text style={s.muted}>Practice ledger · Fictional data</Text>
          {process.env.EXPO_PUBLIC_PRACTICE_SYNC === 'true' && <Button label="Sign in" onPress={connect}><Text style={s.linkText}>Sign in</Text></Button>}
        </View>
        <View style={s.card}>
          <View pointerEvents="none" style={StyleSheet.absoluteFill}>
            {Array.from({length:8},(_,i)=><View key={i} style={[s.orbit,{width:160+i*17,height:160+i*17,right:-85-i*8,top:-75-i*9}]}/>)}
          </View>
          <View style={spread}>
            <View style={row}>
              <Text style={s.balanceLabel}>Available balance</Text>
              <Button label={hidden?'Show amounts':'Hide amounts'} style={s.mini} onPress={()=>hide(!hidden)}>
                <Feather name={hidden?'eye-off':'eye'} color="#f9e6d0" size={17}/>
              </Button>
            </View>
            <Button label="Choose currencies" style={s.currency} onPress={()=>navigate('Currencies')}>
              <Text style={{color:onCard,fontWeight:'600'}}>{currency}</Text><Feather name="chevron-down" size={14} color={onCard}/>
            </Button>
          </View>
          <Text numberOfLines={1} adjustsFontSizeToFit style={s.balance}>{money(totals.bank+totals.cash)}</Text>
          <View style={[row,{borderTopWidth:1,borderColor:'#735443',paddingTop:16}]}>
            {['bank','cash'].map(k=><View key={k} style={{flex:1}}>
              <Text style={s.balanceLabel}>{k==='bank'?'Bank':'Cash'}</Text>
              <Text adjustsFontSizeToFit numberOfLines={1} style={s.subBalance}>{money(totals[k])}</Text>
            </View>)}
          </View>
        </View>
        <View style={[row,{gap:9}]}>
          {['EXPENSE','INCOME','TRANSFER'].map((kind,i)=>
            <Button key={kind} label={'Add '+labels[kind].toLowerCase()} onPress={()=>edit({kind})}
              style={[s.action,{backgroundColor:[palette.expenseBackground,palette.incomeBackground,palette.transferBackground][i]}]}>
              <Feather name={icons[kind]} size={20} color={[palette.danger,green,ink][i]}/>
              <Text style={s.title}>{labels[kind]}</Text>
            </Button>)}
        </View>
        <View style={[spread,{marginVertical:23}]}>
          {['income','spent'].map((k,i)=><View key={k} style={{flex:1,paddingLeft:i?18:1,borderLeftWidth:i,borderColor:palette.border}}>
            <Text style={s.muted}>{i?'Total spent':'Total income'}</Text>
            <Text numberOfLines={1} adjustsFontSizeToFit style={[s.total,{color:i?ink:green}]}>{money(totals[k])}</Text>
          </View>)}
        </View>
      </> : <TextInput accessibilityLabel="Search" style={[s.input,{marginVertical:14}]} placeholder="Search by name"
        placeholderTextColor={muted} value={filter} onChangeText={setFilter}/>}
      <View style={spread}>
        <Text style={s.section}>{home?'Recent activity':screen}</Text>
        <Button style={s.link} label={home?'View all':removed?'Activity':'Trash'} onPress={()=>navigate(home||removed?'Activity':'Trash')}>
          <Text style={s.linkText}>{home?'View all':removed?'Activity':'Trash'}</Text>
        </Button>
      </View>
      {visible.length===0 && <Text style={[s.muted,{paddingVertical:20}]}>{home?'No entries yet. Add an income or expense above.':'No matching entries.'}</Text>}
      {visible.slice(0,home?5:undefined).map(e=>
        <Button key={e.id} label={(removed?'Restore ':'Edit ')+e.title} style={[row,s.item,{gap:12}]}
          onPress={()=>removed ? save({...e,removed:false}) : edit(e)}>
          <View style={s.circle}><Feather name={icons[e.kind]} color={ink} size={17}/></View>
          <View style={{flex:1}}>
            <Text numberOfLines={1} style={s.title}>{e.title}</Text>
            <Text style={s.muted}>{e.kind==='TRANSFER'?'Bank → Cash':labels[e.kind]+' · Bank'}</Text>
          </View>
          <Text style={[s.title,{color:e.kind==='INCOME'?green:ink}]}>{removed?'Restore':
            (hidden?'':e.kind==='EXPENSE'?'−':e.kind==='INCOME'?'+':'')+money(e.amount)}</Text>
        </Button>)}
      {home && <Text style={s.foot}>Practice ledger · Fictional data only{'\n'}Opening balance {money(currency==='INR'?500000:0)}</Text>}
    </>}
    </ScrollView>
    </KeyboardAvoidingView>
    {['9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON) && <TabBar selected={tab} onSelect={chooseTab} disabled={!!draft}/>}
  </SafeAreaView>;
}
function ApplicationContent() {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  useEffect(()=>{prepareOfflineShell().catch(()=>{});},[]);
  const [practice, setPractice] = useState(false);
  return <SafeAreaProvider>
    {practice ? <Dashboard connect={()=>setPractice(false)}/> : <Connected practice={()=>setPractice(true)}/>}
  </SafeAreaProvider>;
}


export default function App(){return <AppearanceProvider><ApplicationContent/></AppearanceProvider>;}
