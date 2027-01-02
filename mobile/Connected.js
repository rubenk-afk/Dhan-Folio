import PayHandoff from './PayHandoff';
import React, {useState, useRef, useEffect} from 'react';
import {View, ScrollView, KeyboardAvoidingView, Platform, AppState, StyleSheet} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {SafeAreaView} from 'react-native-safe-area-context';
import {StatusBar} from 'expo-status-bar';
import Feather from '@expo/vector-icons/Feather';
import {randomUUID} from 'expo-crypto';
import {ink, muted, cream, green, row, spread, Button, s,} from './ui';
import {decimal, rupees, transaction} from './money';
import * as api from './api';
import AuthPanel, {CodeForm} from './AuthPanel';

import UpiReview from './UpiReview';
import RecurringPlans from './RecurringPlans';
import * as reminders from './reminders';
import TabBar from './TabBar';
import offline from './offline';
import detection from './detection';
import GroupBook from './GroupBook';
import MonthlyReport from './MonthlyReport';
import StatementReview from './StatementReview';
import LoanGoalManager from './LoanGoalManager';
import FxTransferManager from './FxTransferManager';
import ValuationRates from './ValuationRates';
import {kolkataToday} from './valuationDate';
import {monthNow} from './month';
import {homeSpending,spendingDisplay} from './homeSpending';
import BudgetManager from './BudgetManager';
import LedgerManager from './LedgerManager';
import ProfileForm from './ProfileForm';
import AppearanceSettings from './AppearanceSettings';
import * as vault from './vault';
const fourth=['4','5','6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
const actions = {
  EXPENSE: ['Expense','arrow-up-right','#f6e7dc','#9e492e'],
  INCOME: ['Income','arrow-down-left','#e5eee1',green],
  TRANSFER: ['Transfer','repeat','#eee8d9',ink]
};
const types = {BANK:'Bank', CASH:'Cash', WALLET:'Wallet', CREDIT_CARD:'Credit card', OTHER:'Other'};
const icons = {BANK:'briefcase', CASH:'dollar-sign', WALLET:'pocket', CREDIT_CARD:'credit-card', OTHER:'layers'};
function distinguishNames(accounts) {
  const names = new Set();
  const repeated = new Set();
  for (const a of accounts) {
    if (names.has(a.name)) repeated.add(a.name);
    names.add(a.name);
  }
  return accounts.map(a=>repeated.has(a.name) ? {...a,name:a.name+' · #'+a.id} : a);
}

async function loadDashboard(token) {
  const snapshot = await api.dashboard(token);
  return {...snapshot,accounts:distinguishNames(snapshot.accounts)};
}

const accountChoices = ['BANK','CASH','WALLET'].map(id=>({id, name:types[id]}));

function Field({label, ...props}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <>
    <Text style={s.field}>{label}</Text>
    <TextInput style={s.input} accessibilityLabel={label} placeholderTextColor={muted} {...props}/>
  </>;
}

function Choices({label, options, selected, onChange, disabled}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <>
    <Text style={s.field}>{label}</Text>
    <View style={[row,{gap:8, flexWrap:'wrap'}]}>
      {options.map(({id,name})=>
        <Button key={id} label={label+' '+name} disabled={disabled} onPress={()=>onChange(id)}
          style={[styles.choice,{backgroundColor:palette.surface,borderColor:palette.border},selected===id && {backgroundColor:ink}]}>
          <Text style={[s.title,selected===id && {color:cream}]}>{name}</Text>
        </Button>)}
    </View>
  </>;
}

function Home({currency,data, hidden, hide, start, busy,viewActivity,manageRates,openReport,
               reimbursementMode,homeReport,homeMonth,showSpending,spendingBlocked,spendingPending}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const actions={
    EXPENSE:['Expense','arrow-up-right',palette.expenseBackground,palette.danger],
    INCOME:['Income','arrow-down-left',palette.incomeBackground,green],
    TRANSFER:['Transfer','repeat',palette.transferBackground,ink]
  };
  const money = (value,unit=currency) => hidden ? '••••••' : value===null?'Separate currencies':unit==='INR'?rupees(value):unit+' '+value;
  const accountName = id => data.accounts.find(a=>a.id===id)?.name || 'Archived account';
  const selectedSpending=homeSpending(homeReport?.report,reimbursementMode,
    Math.floor(homeMonth/12),homeMonth%12+1,spendingBlocked);
  const displayedSpending=spendingDisplay(selectedSpending,hidden,currency);
  const monthLabel=new Date(Date.UTC(Math.floor(homeMonth/12),homeMonth%12,1))
    .toLocaleDateString('en-IN',{month:'long',year:'numeric',timeZone:'UTC'});
  return <>
    <View style={s.card}>
      <View pointerEvents="none" style={StyleSheet.absoluteFill}>
        {Array.from({length:9},(_,i)=><View key={i} style={[s.orbit,{width:150+i*18,height:150+i*18,right:-80-i*7,top:-85-i*9}]}/>)}
      </View>
      <View style={spread}>
        <Text style={s.balanceLabel}>{data.total===null?'Balances by currency':data.estimated?'Estimated value · '+currency:'Total balance · '+currency}</Text>
        <Button label={hidden?'Show amounts':'Hide amounts'} style={s.mini} onPress={()=>hide(!hidden)}>
          <Feather name={hidden?'eye-off':'eye'} size={18} color={onCard}/>
        </Button>
      </View>
      <Text numberOfLines={1} adjustsFontSizeToFit style={s.balance}>{money(data.total)}</Text>
      {data.total===null&&data.accounts.some(a=>a.currency!==currency)&&
        <Text style={s.balanceLabel}>Add or refresh manual rates to see an estimate.</Text>}
      <View style={[row,{gap:8, borderTopWidth:1,borderColor:'#735443',paddingTop:15}]}>
        <Feather name="layers" size={15} color="#ebd6c2"/>
        <Text style={s.balanceLabel}>{data.accounts.length} active {data.accounts.length===1?'account':'accounts'}</Text>
      </View>
    </View>
    {data.accounts.length>0 && <View style={[row,{gap:9,marginBottom:17}]}>
      {Object.entries(actions).map(([type,[label,icon,backgroundColor,color]])=>
        <Button key={type} label={'Add '+label.toLowerCase()} style={[s.action,{backgroundColor}]}
          disabled={busy || (type==='TRANSFER' && data.accounts.length<2)} onPress={()=>start(type)}>
          <Feather name={icon} size={19} color={color}/><Text style={s.title}>{label}</Text>
        </Button>)}
    </View>}
    {showSpending && <View style={[s.item,{backgroundColor:palette.surface,borderWidth:1,
      borderColor:palette.border,borderRadius:16,paddingHorizontal:16,paddingVertical:14,marginBottom:19}]}>
      <Text style={s.title}>This month · {monthLabel}</Text>
      {selectedSpending ? <>
        <Text style={s.muted}>{selectedSpending.title} · {currency}</Text>
        <Text accessibilityLabel={displayedSpending.label}
          style={[s.section,{marginTop:5}]}>{displayedSpending.text}</Text>
        <Text style={s.muted}>{selectedSpending.explanation}</Text>
      </> : <Text accessibilityLiveRegion="polite" style={s.muted}>
        {spendingPending?'Sync pending entries to see current spending.':
          spendingBlocked||homeReport?.status==='unavailable'?'Monthly spending unavailable. Refresh when connected.':
          'Loading monthly spending…'}
      </Text>}
      <Button label="Open monthly report" style={s.link} disabled={busy} onPress={openReport}>
        <Text style={s.linkText}>Open monthly report</Text>
      </Button>
    </View>}
    <View style={spread}>
      <Text style={s.section}>Accounts</Text>
      <Button label="Add account" style={[row,s.link,{gap:5}]} disabled={busy} onPress={()=>start('ACCOUNT')}>
        <Feather name="plus" size={16} color={ink}/><Text style={s.linkText}>Add account</Text>
      </Button>
    </View>
    {data.accounts.some(a=>a.currency!==currency)&&<Button label="Manage valuation rates" style={s.link} disabled={busy} onPress={manageRates}>
      <Text style={s.linkText}>Manage manual valuation rates</Text></Button>}
    {data.accounts.length<2 && <Text style={s.muted}>{data.accounts.length===0?
      'Add your first account to record income and expenses.':'Add another account to record a transfer.'}</Text>}
    {data.accounts.map(a=>
      <View key={a.id} style={[row,s.item,{gap:12}]}>
        <View style={s.circle}><Feather name={icons[a.type]} size={17} color={ink}/></View>
        <View style={{flex:1}}><Text style={s.title}>{a.name}</Text>
          {a.name!==types[a.type] && <Text style={s.muted}>{types[a.type]}</Text>}
          {a.valuationStatus==='CURRENT'&&<Text style={s.muted}>{hidden?'Estimated value hidden':
            '≈ '+money(a.ledgerValue,currency)+' · 1 '+a.currency+' = '+a.valuationRate+' '+currency} · rate dated {a.rateDate} · recorded {a.rateRecordedAt?.slice(0,16)} UTC</Text>}
          {a.valuationStatus==='MISSING'&&<Text style={s.muted}>No manual {a.currency} rate · estimate unavailable</Text>}
          {a.valuationStatus==='STALE'&&<Text style={s.muted}>Rate dated {a.rateDate} is over seven days old · estimate unavailable</Text>}
        </View>
        <Text style={[s.title,{maxWidth:'63%'}]}>{money(a.balance,a.currency||currency)}</Text>
      </View>)}
    <View style={[spread,{marginTop:24,marginBottom:8}]}>
      <Text style={s.section}>Recent activity</Text>
      {viewActivity && <Button label="View all transactions" style={s.link} disabled={busy} onPress={viewActivity}><Text style={s.linkText}>View all</Text></Button>}
    </View>
    {!data.recent.length && <Text style={s.muted}>Your latest transactions will appear here.</Text>}
    {data.recent.map(t=>{
      const [label,icon,backgroundColor,color] = actions[t.type];
      const route = [t.sourceId,t.destinationId].filter(Boolean).map(accountName).join(' → ');
      const date = new Date(t.occurredAt).toLocaleDateString('en-IN',{day:'numeric',month:'short'});
      return <View key={t.id} style={[row,s.item,{gap:12}]}>
        <View style={[s.circle,{backgroundColor}]}><Feather name={icon} size={17} color={color}/></View>
        <View style={{flex:1}}><Text style={s.title}>{t.description || label}</Text>
          <Text style={s.muted}>{date} · {route}</Text>
          {t.nativeAmount&&<Text style={s.muted}>{hidden?'Foreign amount hidden':
            t.nativeCurrency+' '+t.nativeAmount+' at a recorded manual rate'}</Text>}</View>
        <Text style={[s.title,{color,maxWidth:'54%'}]}>
          {hidden?'':t.type==='EXPENSE'?'−':t.type==='INCOME'?'+':''}{money(t.amount)}
        </Text>
      </View>;
    })}
    <Text style={s.foot}>Up to 20 recent transactions · Online lesson</Text>
  </>;
}

export default function Connected({practice}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const offlineLesson=['10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
  const [cache,setCache]=useState(null);
  const [syncStatus,setSyncStatus]=useState('');
  const viewSession=useRef(null);
  const syncInFlight=useRef(false);
  function displayCache(state) {
    setCache(state);setProfile(state.profile);hide(state.profile.hideBalances);
    setData({...state.dashboard,accounts:distinguishNames(state.dashboard.accounts)});
  }
  const [plans,setPlans]=useState([]);
  const recurringLesson=process.env.EXPO_PUBLIC_LESSON==='11';
  const [profile,setProfile]=useState(null);
  const [management,setManagement]=useState(null);
  const [tab,setTab]=useState('Home');
  const fiveTabs=['9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
  const [editing,setEditing]=useState(false);
  const [restoring,setRestoring]=useState(fourth);
  const currency=profile?.currency || 'INR';
  const [homeMonth,setHomeMonth]=useState(monthNow);
  const [homeReport,setHomeReport]=useState(null);
  const [homeRefresh,setHomeRefresh]=useState(0);
  async function enter(session) {
    setToken(session);viewSession.current=session;
    if(offlineLesson) {
      const p=await api.request('profile',session);
      if(p.onboarded) {
        const state=await offline.connect(session);
        if(viewSession.current===session) {displayCache(state);setSyncStatus('Saved balances available offline');}
        return;
      }
    }
    const p=await api.request('profile',session);
    setProfile(p);hide(p.hideBalances);
    if(p.onboarded) setData(await loadDashboard(session));
  }
  async function restore() {
    try {
      if(await vault.locked() && !await vault.unlock()) throw Error('Unlock to open this ledger.');
      const session=await api.restore();
      if(session) await enter(session);
      setRestoring(false);
    } catch(e){
      if(offlineLesson && e.status===0) {
        const saved=await offline.offline();
        if(saved) {
          viewSession.current=saved.session;setToken(saved.session);displayCache(saved.state);
          setSyncStatus('Offline · showing saved balances');setRestoring(false);return;
        }
        clear();setError(e.message);setRestoring(false);return;
      }
      if(e.status===401){if(recurringLesson) await reminders.stop();if(offlineLesson) await offline.forget();clear();setRestoring(false);}
      else setError(e.message);
    }
  }
  useEffect(()=>{if(fourth) restore();},[]);
  const [legacyEmail,setLegacyEmail] = useState('');
  const [linking,setLinking] = useState(false);
  const [linked,setLinked] = useState(false);
  const [token,setToken] = useState(null);
  const [data,setData] = useState(null);
  const [form,setForm] = useState(null);
  const [hidden,hide] = useState(false);
  const [error,setError] = useState('');
  const [busy,setBusy] = useState(false);
  const lock = useRef(false);
  const pendingForHome=!!cache?.pending?.length;
  const offlineForHome=offlineLesson && (syncStatus.startsWith('Offline') ||
    syncStatus.startsWith('Sync paused') || syncStatus==='Saved balances available offline');
  useEffect(()=>{
    const check=()=>setHomeMonth(monthNow());
    const timer=setInterval(check,60000);
    const listener=AppState.addEventListener('change',state=>{if(state==='active')check();});
    return ()=>{clearInterval(timer);listener.remove();};
  },[]);
  useEffect(()=>{
    if(!token || tab!=='Home')return;
    const timer=setInterval(()=>setHomeRefresh(value=>value+1),60000);
    return ()=>clearInterval(timer);
  },[token,tab]);
  useEffect(()=>{
    if(!token || !profile?.onboarded || !data || tab!=='Home' || management || editing)return;
    if(pendingForHome || offlineForHome){
      setHomeReport({status:pendingForHome?'pending':'unavailable',report:null});return;
    }
    let active=true;
    setHomeReport({status:'loading',report:null});
    api.request('analytics/report?year='+Math.floor(homeMonth/12)+'&month='+(homeMonth%12+1),token)
      .then(report=>{if(active && viewSession.current===token)setHomeReport({status:'ready',report});})
      .catch(()=>{if(active && viewSession.current===token)
        setHomeReport({status:'unavailable',report:null});});
    return ()=>{active=false;};
  },[token,profile?.onboarded,profile?.reimbursementMode,!!data,tab,management,editing,
    pendingForHome,offlineForHome,homeMonth,homeRefresh]);
  useEffect(()=>{
    if(!fourth || !token || Platform.OS==='web') return;
    let active=true;
    const listener=AppState.addEventListener('change',async state=>{
      if(state==='background' && await vault.locked() && active){
        clear();setError('Unlock to open this ledger.');setRestoring(true);
      }
    });
    return ()=>{active=false;listener.remove();};
  },[token]);
  const isAccount = form?.type==='ACCOUNT';
  const update = patch => {setError(''); setForm({...form,...patch});};

  function clear() {
    viewSession.current=null;setCache(null);setPlans([]);
    setHomeReport(null);
    setTab('Home');setManagement(null);setProfile(null);setEditing(false);setToken(null); setData(null); setForm(null); setLegacyEmail(''); setLinked(false); setLinking(false); hide(false);
  }
  async function run(action) {
    if (lock.current) return;
    lock.current = true; setBusy(true); setError('');
    try {await action(); return true;}
    catch (e) {
      if (token && e.status===401 && !linking) {if(recurringLesson) await reminders.stop();if(offlineLesson) await offline.forget();clear();}
      setError(e.message);
    } finally {lock.current=false;setBusy(false);}
  }
  function signedIn(session, address) {
    if(fourth) return enterAfterVerification(session);
    setLegacyEmail(address);
    setToken(session.accessToken);
    return run(async()=>setData(await loadDashboard(session.accessToken)));
  }
  async function enterAfterVerification(session) {
    await api.accept(session);await enter(session);
  }
  function beginLink() {
    return run(async()=>{ await api.startLink(token); setLinking(true); });
  }
  function confirmLink(code) {
    return run(async()=>{
      await api.link(token,code);
      setLinking(false); setLegacyEmail(''); setLinked(true);
    });
  }
  async function signOut() {
    if(recurringLesson) await reminders.stop();
    if(detection) detection.configure("",false,false);
    if(fourth){
      await api.forget(token);
      if(offlineLesson) await offline.forget();
      clear();return;
    }
    try { await api.logout(token); }
    catch (e) {if (e.status!==401) setError('Signed out here. Server logout could not be confirmed.');}
    finally {clear();}
  }
  async function afterLocalDeletion() {
    let cleanupFailed=false;
    if(recurringLesson)try{await reminders.stop();}catch{cleanupFailed=true;}
    if(detection)detection.configure('',false,false);
    if(offlineLesson)try{await offline.purge(profile.id);}catch{cleanupFailed=true;}
    try{await vault.save(null);}catch{cleanupFailed=true;}
    clear();
    if(cleanupFailed)setError('The local account was deleted, but this device could not clear every cached item. Clear this app’s storage before using it again.');
  }
  const sixth=['6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
  function start(type) {
    if(sixth && ['INCOME','EXPENSE'].includes(type)) return run(async()=>{
      let categories;
      try {categories=await api.request('categories',token);}
      catch(e){if(offlineLesson && e.status===0 && cache) categories=cache.categories;else throw e;}
      begin(type,categories.filter(c=>c.type===type));
    });
    begin(type,[]);
  }
  function begin(type,categories) {
    setError('');
    const ledgerAccounts=data.accounts.filter(a=>(a.currency||currency)===currency);
    setForm({type, categories, occurredAt:new Date().toISOString(), name:'', value:'', ledgerValue:'',ledgerPerNative:'',
      conversionDate:kolkataToday(),accountType:'BANK', accountCurrency:currency, from:ledgerAccounts[0]?.id,
      to:ledgerAccounts[type==='TRANSFER'?1:0]?.id, requestId:randomUUID()});
  }
  async function save() {
    if (isAccount) {
      const initialBalance = decimal(form.value,true);
      if (!form.name.trim() || !initialBalance) throw new Error('Enter a name and opening balance of zero or more.');
      try {await api.createAccount(token,{name:form.name.trim(),type:form.accountType,initialBalance,currency:form.accountCurrency});}
      catch (e) {
        if (e.status===0 || e.status>=500) {
          setForm(null); setData(null);
          throw new Error('Account creation unconfirmed. Refresh and check the list before trying again.');
        }
        throw e;
      }
    } else {
      const chosen=data.accounts.find(a=>a.id===(form.type==='INCOME'?form.to:form.from));
      const foreign=form.type!=='TRANSFER' && chosen && (chosen.currency||currency)!==currency;
      const payload = transaction(form,form.type==='TRANSFER'?data.accounts.filter(a=>(a.currency||currency)===currency):data.accounts,form.requestId);
      if(form.categoryId) payload.categoryId=form.categoryId;
      if(foreign){
        const ledgerAmount=decimal(form.ledgerValue);
        if(!ledgerAmount || !/^\d{1,12}(\.\d{1,12})?$/.test(form.ledgerPerNative) ||
            !/[1-9]/.test(form.ledgerPerNative) || !/^\d{4}-\d{2}-\d{2}$/.test(form.conversionDate))
          throw Error('Enter the exact ledger amount, positive manual rate and rate date. The server checks their conversion.');
        payload.nativeAmount=payload.amount;payload.amount=ledgerAmount;
        payload.ledgerPerNative=form.ledgerPerNative;payload.conversionDate=form.conversionDate;
        payload.occurredAt=form.occurredAt;
      }
      if(offlineLesson) {
        payload.occurredAt=form.occurredAt;
        const state=await offline.enqueue(cache.owner,payload);
        displayCache(state);setForm(null);setSyncStatus('Saved on this device · waiting to sync');
        await syncOffline();
        return;
      }
      try {await api.record(token,payload);}
      catch (e) {
        if (e.status===0 || e.status>=500) {
          setForm({...form,uncertain:true});
          throw new Error('Save unconfirmed. Retry this entry with the same request ID, or go back and refresh to check.');
        }
        throw e;
      }
    }
    setForm(null); setData(null);
    try {setData(await loadDashboard(token));setHomeRefresh(value=>value+1);}
    catch (e) {
      if (e.status===401) throw e;
      throw new Error('Saved. Refresh the dashboard to load your updated balance.');
    }
  }
  const editable = !busy && !form?.uncertain;
  function chooseTab(next) {
    if(busy || form?.uncertain) return;
    setTab(next);setManagement(null);setEditing(false);setForm(null);setError('');
    if(next==='Activity') setManagement('Transactions');
    if(next==='Home' && token) run(refreshDashboard);

  }
  async function leaveSection() {
    await refreshDashboard();
    setManagement(null);setEditing(false);
    if(tab==='Activity') setTab('Home');
  }
  async function refreshDashboard() {
    if(offlineLesson && cache) {await syncOffline();setHomeRefresh(value=>value+1);return;}
    setData(await loadDashboard(token));
    setHomeRefresh(value=>value+1);
  }
  async function syncOffline() {
    const session=viewSession.current;
    if(!cache || !session || syncInFlight.current) return;
    syncInFlight.current=true;
    setSyncStatus('Syncing…');
    try {
      const state=await offline.sync(cache.owner,session);
      if(viewSession.current!==session) return;
      displayCache(state);
      setSyncStatus(state.pending.some(row=>row.status==='blocked')?'A queued entry needs attention':
        state.pending.length?'Entries awaiting sync':'Up to date');
    }catch(e){
      if(viewSession.current!==session) return;
      if(e.status===401) {if(recurringLesson) await reminders.stop();await offline.forget();clear();setError('Sign in again to sync. Your queued entries are retained for this account.');return;}
      setSyncStatus(e.status===0?'Offline · entries saved on this device':'Sync paused · '+e.message);
    } finally {syncInFlight.current=false;}
  }
  useEffect(()=>{
    if(!offlineLesson || !cache || !token) return;
    let alive=true;
    const tick=()=>{if(alive && !lock.current) syncOffline().catch(e=>setError(e.message));};
    tick();
    const timer=setInterval(tick,15000);
    const listener=AppState.addEventListener('change',state=>{if(state==='active') tick();});
    if(Platform.OS==='web') globalThis.addEventListener('online',tick);
    return ()=>{
      alive=false;clearInterval(timer);listener.remove();
      if(Platform.OS==='web') globalThis.removeEventListener('online',tick);
    };
  },[token,cache?.owner]);
  useEffect(()=>{
    if(!recurringLesson || !token || !profile?.id) return;
    let alive=true;
    const refresh=async()=>{
      try {
        const list=await api.request('recurring',token);
        if(!alive) return;
        setPlans(list);await reminders.refresh(profile.id,list);
      }catch(e){/* Offline entry creation remains available while plans are unreachable. */}
    };
    refresh();
    const timer=setInterval(refresh,60000);
    const listener=AppState.addEventListener('change',state=>{if(state==='active') refresh();});
    return ()=>{alive=false;clearInterval(timer);listener.remove();};
  },[token,profile?.id]);
  function openSection(section) {
    setManagement(section);setEditing(false);setError('');
  }
  const page = form?.type || management || (linking?'link':token?tab:'login');
  const selectedEntryAccount=form && !isAccount && form.type!=='TRANSFER' ?
    data?.accounts.find(a=>a.id===(form.type==='INCOME'?form.to:form.from)):null;
  const foreignEntry=!!selectedEntryAccount && (selectedEntryAccount.currency||currency)!==currency;
  return <SafeAreaView style={{flex:1,backgroundColor:cream}}>
    <StatusBar style={appearanceMode==='dark'?'light':'dark'}/>
    <KeyboardAvoidingView style={{flex:1}} behavior={Platform.OS==='ios'?'padding':undefined}>
    <View pointerEvents="none" style={StyleSheet.absoluteFill}>
      {Array.from({length:42},(_,i)=><View key={i} style={{position:'absolute',top:i*25,width:'100%',height:1,backgroundColor:palette.grid}}/>)}
      {Array.from({length:22},(_,i)=><View key={i} style={{position:'absolute',left:(i-10)*25,marginLeft:'50%',width:1,height:'100%',backgroundColor:palette.grid}}/>)}
    </View>
    <ScrollView contentContainerStyle={s.main} keyboardShouldPersistTaps="handled" key={page}>
      <View style={spread}>
        {form ? <Button label="Back" disabled={busy} style={[row,{gap:6,minHeight:44}]}
          onPress={()=>{setError('');setForm(null);if(form.uncertain) setData(null);}}>
          <Feather name="arrow-left" size={19} color={ink}/><Text style={s.title}>Back</Text>
        </Button> : <View style={[row,{gap:10}]}><Text style={s.logo}>DF</Text><Text style={s.brand}>Dhan Folio</Text></View>}
        {token && !form && !linking && <View style={row}>
          {!fiveTabs && !management && fourth && profile?.onboarded && <Button label="Profile" style={s.link} onPress={()=>{setTab('Profile');setEditing(true);}}><Text style={s.linkText}>Profile</Text></Button>}
          {(!fourth || (profile?.onboarded && !management && !editing && tab==='Home')) && <Button label="Refresh" style={s.mini} disabled={busy} onPress={()=>run(refreshDashboard)}>
            <Feather name="refresh-cw" size={17} color={ink}/>
          </Button>}
          <Button label="Sign out" disabled={busy} style={s.link} onPress={()=>run(signOut)}><Text style={s.linkText}>Sign out</Text></Button>
        </View>}
      </View>
      {restoring ? <Button label="Restore session" style={s.link} onPress={()=>run(restore)}><Text style={s.title}>{error || 'Opening ledger…'} · Retry</Text></Button> : !token ? <AuthPanel practice={practice} complete={signedIn} notice={error}/> :
        linking ? <CodeForm linking email={legacyEmail} {...{busy,error}} submit={confirmLink}
          cancel={()=>{setLinking(false);setError('');}} resend={beginLink}/> : form ? <>
        <Text style={s.heading}>{isAccount?'Add account':actions[form.type][0]}</Text>
        <Text style={s.muted}>{isAccount?'Enter the balance you already have.':form.type==='TRANSFER'?
          'Record money moved between accounts. No payment is sent.':foreignEntry?
          'This foreign entry saves on this device with a fixed manual conversion snapshot, then syncs when connected.':
          (offlineLesson?'This entry saves on this device, then syncs when connected.':'This entry updates the selected account in MySQL.')}</Text>
        <Field label="Name" value={form.name} editable={editable} maxLength={100} placeholder={isAccount?'e.g. Savings':form.type==='INCOME'?'e.g. Freelance work':form.type==='TRANSFER'?'e.g. ATM':'e.g. Tea'}
          onChangeText={name=>update({name})}/>
        <Field label={(isAccount?'Opening balance · ':'Amount · ')+(isAccount?form.accountCurrency:
          (selectedEntryAccount?.currency||currency))} value={form.value} placeholder="0.00" editable={editable}
          keyboardType="decimal-pad" maxLength={20} onChangeText={value=>update({value})}/>
        {foreignEntry && <>
          <Text style={s.muted}>Foreign entries save on this device with an exact manual conversion snapshot, then sync when connected. Reports and category budgets use the ledger amount; the account changes by the native amount. Refunds remain online review actions.</Text>
          <Field label={'Ledger amount · '+currency} value={form.ledgerValue} placeholder="0.00" editable={editable}
            keyboardType="decimal-pad" maxLength={20} onChangeText={ledgerValue=>update({ledgerValue})}/>
          <Field label={currency+' per 1 foreign unit'} value={form.ledgerPerNative} placeholder="0.00" editable={editable}
            keyboardType="decimal-pad" maxLength={28} onChangeText={ledgerPerNative=>update({ledgerPerNative})}/>
          <Field label="Conversion rate date · YYYY-MM-DD" value={form.conversionDate} editable={editable}
            maxLength={10} onChangeText={conversionDate=>update({conversionDate})}/>
        </>}
        {!!form.categories?.length && <Choices label="Category" selected={form.categoryId || 0} disabled={!editable}
          options={[{id:0,name:'Uncategorized'},...form.categories]} onChange={categoryId=>update({categoryId})}/>}
        {isAccount ? <><Choices label="Type" selected={form.accountType} options={accountChoices} disabled={!editable}
          onChange={accountType=>update({accountType})}/><Choices label="Currency" selected={form.accountCurrency}
          options={['INR','USD','EUR','GBP','AED'].map(id=>({id,name:id}))} disabled={!editable}
          onChange={accountCurrency=>update({accountCurrency})}/></> : <>
          {form.type!=='INCOME' && <Choices label="From" selected={form.from} options={form.type==='TRANSFER'?data.accounts.filter(a=>(a.currency||currency)===currency):data.accounts}
            disabled={!editable} onChange={from=>update({from,...(form.to===from?{to:form.from}:{})})}/>}
          {form.type!=='EXPENSE' && <Choices label="To" selected={form.to} options={form.type==='TRANSFER'?data.accounts.filter(a=>(a.currency||currency)===currency):data.accounts}
            disabled={!editable} onChange={to=>update({to,...(form.from===to?{from:form.to}:{})})}/>}
        </>}
      </> : null}
      {offlineLesson && cache && token && <View style={s.item}>
        <Text accessibilityLiveRegion="polite" style={s.title}>{syncStatus}</Text>
        <Text style={s.muted}>Confirmed balances saved {new Date(cache.savedAt).toLocaleString()}. Pending entries are shown below.</Text>
        <Button label="Sync now" style={s.link} disabled={busy} onPress={()=>run(syncOffline)}><Text style={s.linkText}>Sync now</Text></Button>
        {cache.pending.map(entry=>{const entryKey=entry.payload.clientRequestId||entry.payload.clientOperationId;
          const original=entry.kind && [...(cache.transactions||[]),...(cache.trash||[])].find(row=>row.id===entry.id);
          return <View key={entryKey} style={s.item}>
          <Text style={s.title}>{entry.kind?`${['edit','foreign-edit'].includes(entry.kind)?'Edit':entry.kind==='trash'?'Trash':'Restore'} · ${original?.description||'Transaction #'+entry.id}`:
            entry.payload.description+' · '+(hidden?'••••':currency+' '+entry.payload.amount)}</Text>
          {!!entry.foreign&&<Text style={s.muted}>{hidden?'Native amount hidden':entry.kind==='foreign-edit'?
            'Original '+entry.foreign.currency+' '+entry.foreign.nativeAmount+' → '+entry.payload.nativeAmount+
            ' · reporting '+currency+' '+entry.foreign.amount+' → '+entry.payload.amount+
            ' · manual rate '+entry.payload.ledgerPerNative+' dated '+entry.payload.conversionDate:entry.kind?
            'Original '+entry.foreign.currency+' '+entry.foreign.nativeAmount+' · reporting '+currency+' '+entry.foreign.amount:
            entry.foreign.currency+' '+entry.payload.nativeAmount+' · reporting '+currency+' '+entry.payload.amount+
            ' · manual rate '+entry.payload.ledgerPerNative+' dated '+entry.payload.conversionDate}</Text>}
          <Text style={s.muted}>{entry.kind?'Revision '+entry.payload.expectedRevision:entry.payload.type} · {entry.status==='blocked'?'Needs review · '+entry.error:'Waiting for server confirmation'}</Text>
          {entry.latest && <Text style={s.muted}>Server now shows revision {entry.latest.revision} · {entry.latest.description} · {hidden?'••••':currency+' '+entry.latest.amount}. Remove this queued change, refresh and make a new edit if still needed.</Text>}
          {entry.status==='blocked' && <>
            {![404,409,410].includes(entry.code) && <Button label="Retry rejected entry" disabled={busy} style={s.link} onPress={()=>run(async()=>{
              displayCache(await offline.resolve(cache.owner,entryKey,false));await syncOffline();
            })}><Text style={s.linkText}>Retry after resolving the issue</Text></Button>}
            <Button label="Remove rejected entry" disabled={busy} style={s.link} onPress={()=>run(async()=>{
              displayCache(await offline.resolve(cache.owner,entryKey,true));
            })}><Text style={s.linkText}>Remove rejected entry</Text></Button>
          </>}
        </View>})}
      </View>}
      {token && !linking && !!error && <Text accessibilityRole="alert" style={s.warning}>{error}</Text>}
      {recurringLesson && token && tab==='Home' && !form && !editing && !management && plans.some(p=>p.reminderDue) &&
        <Button label="Review recurring reminders" disabled={busy} style={s.item} onPress={()=>{setTab('Insights');openSection('Recurring');}}>
          <Text style={s.title}>{plans.filter(p=>p.reminderDue).length} recurring reminders</Text>
          <Text style={s.linkText}>Review upcoming and overdue entries</Text>
        </Button>}
      {token && tab==='Activity' && !form && !editing && <View style={[row,{gap:12}]}>
        <Button label="Add expense" style={s.link} disabled={busy} onPress={()=>start('EXPENSE')}><Text style={s.linkText}>Add expense</Text></Button>
        <Button label="Add income" style={s.link} disabled={busy} onPress={()=>start('INCOME')}><Text style={s.linkText}>Add income</Text></Button>
      </View>}
      {restoring || !token || linking ? null : fourth && !profile ? <Button label="Load profile" onPress={()=>run(()=>enter(token))}><Text>Load profile</Text></Button> :
        fourth && (editing || !profile.onboarded) ? <ProfileForm {...{profile,token,run,busy}} onDeleted={afterLocalDeletion} back={()=>{setEditing(false);if(!fiveTabs) setTab('Home');}} finish={async p=>{
          setProfile(p);hide(p.hideBalances);setEditing(false);if(offlineLesson) await enter(token);else setData(await loadDashboard(token));
        }}/> : form ? <Button label="Save" style={s.primary} disabled={busy} onPress={()=>run(save)}>
        <Text style={s.primaryText}>{busy?'Saving…':form.uncertain?'Retry save':isAccount?'Save account':'Save entry'}</Text>
      </Button> : !management && tab==='Profile' ? <>
        <Text style={s.heading}>Settings</Text>
        <AppearanceSettings/>
        <Text style={s.title}>{profile?.name}</Text><Text style={s.muted}>{profile?.email}</Text>
        <Text style={s.muted}>Ledger currency · {currency}</Text>
        <Button label="Personal details and security" style={s.primary} disabled={busy} onPress={()=>setEditing(true)}><Text style={s.primaryText}>Personal details and security</Text></Button>
        <Button label="Manage accounts" style={s.link} disabled={busy} onPress={()=>openSection('Accounts')}><Text style={s.linkText}>Accounts</Text></Button>
        <Button label="Manual valuation rates" style={s.link} disabled={busy} onPress={()=>setManagement('Rates')}><Text style={s.linkText}>Manual valuation rates</Text></Button>
        <Button label="Compare statement CSV" style={s.link} disabled={busy} onPress={()=>openSection('Statement')}><Text style={s.linkText}>Compare statement CSV</Text></Button>
        <Button label="Add account" style={s.link} disabled={busy} onPress={()=>start('ACCOUNT')}><Text style={s.linkText}>Add account</Text></Button>
        <Button label="Manage categories" style={s.link} disabled={busy} onPress={()=>openSection('Budgets')}><Text style={s.linkText}>Categories and budgets</Text></Button>
        <Button label="Shared expenses" style={s.link} disabled={busy} onPress={()=>openSection('Groups')}><Text style={s.linkText}>Shared expenses</Text></Button>
      </> : !management && tab==='Pay' ? <>
        <Text style={s.heading}>Pay and review</Text>
        <PayHandoff token={token} currency={currency} onReview={()=>setManagement('UPI')}/>
        <Text style={s.muted}>Review detected UPI payments before adding them to your ledger.</Text>
        <Button label="UPI review" style={s.primary} disabled={busy} onPress={()=>setManagement('UPI')}><Text style={s.primaryText}>UPI review</Text></Button>
        <Button label="Record a transfer" style={s.link} onPress={()=>start('TRANSFER')}><Text style={s.linkText}>Record a transfer</Text></Button>
        <Button label="Currency transfer" style={s.link} onPress={()=>setManagement('FX')}><Text style={s.linkText}>Currency transfer</Text></Button>
      </> : !management && tab==='Insights' ? <>
        <Text style={s.heading}>Insights</Text>
        {recurringLesson && <Button label="Recurring transactions" disabled={busy} style={s.link} onPress={()=>openSection('Recurring')}><Text style={s.linkText}>Recurring transactions and reminders</Text></Button>}
        <Text style={s.muted}>See monthly cash flow and spending limits.</Text>
        <Button label="Monthly report" style={s.primary} disabled={busy} onPress={()=>setManagement('Report')}><Text style={s.primaryText}>Monthly report</Text></Button>
        <Button label="Categories and budgets" style={s.link} disabled={busy} onPress={()=>setManagement('Budgets')}><Text style={s.linkText}>Categories and budgets</Text></Button>
        <Button label="Shared expenses" style={s.link} disabled={busy} onPress={()=>setManagement('Groups')}><Text style={s.linkText}>Shared expenses</Text></Button>
        <Button label="Loans and savings goals" style={s.link} disabled={busy} onPress={()=>setManagement('Loans')}><Text style={s.linkText}>Loans and savings goals</Text></Button>
      </> : management==='Recurring' ? <RecurringPlans {...{token,currency,hidden,run,busy}} owner={profile.id} onUpdate={setPlans} close={()=>run(leaveSection)}/> : management==='UPI' ? <UpiReview {...{token,currency,run,busy}} close={()=>run(leaveSection)} backLabel={tab==='Activity'?'Back to Home':'Back to '+tab}/> : management==='Groups' ? <GroupBook {...{token,currency,hidden,run,busy}} close={()=>run(leaveSection)} backLabel={tab==='Activity'?'Back to Home':'Back to '+tab}/> : management==='Statement' ? <StatementReview {...{token,run,busy,hidden}} close={()=>run(leaveSection)}/> : management==='FX' ? <FxTransferManager {...{token,hidden,run,busy}} close={()=>run(leaveSection)}/> : management==='Rates' ? <ValuationRates {...{token,currency,hidden,run,busy}} close={()=>run(leaveSection)}/> : management==='Loans' ? <LoanGoalManager {...{token,currency,hidden,run,busy}} close={()=>run(leaveSection)}/> : management==='Report' ? <MonthlyReport {...{token,currency,hidden,run,busy}} close={()=>run(leaveSection)} backLabel={tab==='Activity'?'Back to Home':'Back to '+tab}/> : management==='Budgets' ? <BudgetManager {...{token,currency,hidden,run,busy}} close={()=>run(leaveSection)} backLabel={tab==='Activity'?'Back to Home':'Back to '+tab}/> : management ? <LedgerManager key={management} initial={management} {...{token,currency,hidden,run,busy}}
        offlineLedger={offlineLesson?offline:null} offlineCache={offlineLesson?cache:null}
        onOfflineChange={displayCache} refreshOffline={offlineLesson?syncOffline:null}
        close={()=>run(leaveSection)} backLabel={tab==='Activity'?'Back to Home':'Back to '+tab}/> : data ? <>
        {!!legacyEmail && <Button label="Link Supabase" style={s.link} disabled={busy} onPress={beginLink}>
          <Text style={s.linkText}>Link Supabase by email code</Text></Button>}
        {linked && <Text style={{color:green}}>Linked. Next time, sign in with an email code.</Text>}
        {!fiveTabs && <View>{['Accounts','Transactions','Budgets','Report','Groups'].map(section=>
          <Button key={section} label={section} disabled={busy} style={s.link} onPress={()=>openSection(section)}><Text style={s.linkText}>{section}</Text></Button>)}</View>}
        <Home {...{currency,data,hidden,hide,start,busy}} viewActivity={()=>chooseTab('Activity')}
          manageRates={()=>setManagement('Rates')} openReport={()=>setManagement('Report')}
          reimbursementMode={profile?.reimbursementMode||'CASH_BASED'}
          homeReport={homeReport} homeMonth={homeMonth} showSpending={fourth&&!!profile?.onboarded}
          spendingBlocked={pendingForHome||offlineForHome} spendingPending={pendingForHome}/>
      </> :
        <Button label="Reload dashboard" style={s.primary} disabled={busy} onPress={()=>run(refreshDashboard)}>
          <Text style={s.primaryText}>{busy?'Loading…':'Reload dashboard'}</Text>
        </Button>}
    </ScrollView>
    </KeyboardAvoidingView>
    {token && profile?.onboarded && fiveTabs && <TabBar selected={tab} onSelect={chooseTab} disabled={busy || !!form || editing || linking}/>}
  </SafeAreaView>;
}

const styles = StyleSheet.create({
  choice:{paddingHorizontal:16,paddingVertical:12,borderRadius:15,borderColor:'#d8cdbf',borderWidth:1,backgroundColor:'#fffdf8'}
});
