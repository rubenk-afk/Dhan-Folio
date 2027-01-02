import React,{useEffect,useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {Button,s,} from './ui';
import {request} from './api';
import {randomUUID} from 'expo-crypto';
import {remaining,reviewedAmount,refunded,foreignQuote} from './refundReview';
import {decimal} from './money';
import {reviewForeignCorrection} from './foreignCorrection';

function Action({label,go,disabled}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <Button label={label} disabled={disabled} style={s.link} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
}
function Field({label,value,change,max}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label} style={s.input} value={value || ''}
    maxLength={max} onChangeText={change}/></>;
}
export default function LedgerManager({initial,token,currency,hidden,run,busy,close,
    offlineLedger,offlineCache,onOfflineChange,refreshOffline,backLabel='Back to dashboard'}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const accounts=initial==='Accounts';
  const [categories,setCategories]=useState([]);
  const [accountRows,setAccountRows]=useState([]);
  const sixth=['6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
  const [items,setItems]=useState(null);
  const [draft,setDraft]=useState(null);
  const [archived,setArchived]=useState(false);
  const [trashView,setTrashView]=useState(false);
  const [trashConfirm,setTrashConfirm]=useState(false);
  const [notice,setNotice]=useState('');
  const [search,setSearch]=useState('');
  const [archiveConfirm,setArchiveConfirm]=useState(false);
  const [refundReview,setRefundReview]=useState(null);
  const [foreignReview,setForeignReview]=useState(null);
  const [categoryReview,setCategoryReview]=useState(undefined);
  const [detailsReviewed,setDetailsReviewed]=useState(false);
  async function load(showArchived=archived,showTrash=trashView) {
    const path=accounts?(showArchived?'accounts/archived':'accounts'):(showTrash?'transactions/trash':'transactions');
    let rows,offlineFallback=false;
    try {rows=await request(path,token);}
    catch(e) {
      if(e.status!==0 || !offlineCache || accounts) throw e;
      rows=showTrash?offlineCache.trash:offlineCache.transactions;
      if(!Array.isArray(rows)) throw Error('Reconnect once to save transaction history for offline review.');
      offlineFallback=true;
      setNotice('Offline · showing the last confirmed snapshot. Saved changes appear in the sync queue.');
    }
    if(!accounts && !offlineFallback && offlineLedger && offlineCache)
      onOfflineChange(await offlineLedger.cacheTransactions(offlineCache.owner,showTrash,rows));
    if(sixth && !accounts) {
      try {setCategories(offlineFallback?offlineCache.categories:await request('categories',token));}
      catch(e) {if(e.status!==0 || !offlineCache) throw e;setCategories(offlineCache.categories);}
    }
    if(!accounts) {
      try {setAccountRows(offlineFallback?offlineCache.dashboard.accounts:await request('accounts',token));}
      catch(e) {if(e.status!==0 || !offlineCache) throw e;setAccountRows(offlineCache.dashboard.accounts);}
    }
    setItems(rows);setArchived(showArchived);setTrashView(showTrash);setDraft(null);setArchiveConfirm(false);setTrashConfirm(false);setRefundReview(null);setForeignReview(null);setCategoryReview(undefined);setDetailsReviewed(false);
  }
  useEffect(()=>{run(()=>load(false));},[]);
  function edit(key,value){setDraft({...draft,[key]:value});setDetailsReviewed(false);}
  async function mutate(kind,payload,path,method) {
    if(offlineCache?.pending.some(entry=>entry.kind && String(entry.id)===String(draft.id)))
      throw Error('Resolve the earlier saved change to this transaction before editing it again.');
    try {await request(path,token,payload,method);}
    catch(e) {
      if(draft.nativeAmount && kind==='edit' && (e.status===0 || e.status>=500))
        throw Error('Foreign amount and rate changes need online review. Reconnect and refresh before retrying.');
      if(draft.nativeAmount && e.status>=500)
        throw Error('Foreign transaction change is unconfirmed. Reconnect and refresh before retrying.');
      if(!offlineLedger || !offlineCache || (e.status!==0 && e.status<500)) throw e;
      const state=await offlineLedger.enqueueMutation(offlineCache.owner,{kind,id:draft.id,payload});
      onOfflineChange(state);
      setNotice('Saved on this device. Confirmed balances stay unchanged until sync succeeds.');
      return false;
    }
    if(refreshOffline) await refreshOffline();
    setNotice('');
    return true;
  }
  async function save(){
    const name=(accounts?draft.name:draft.description||'').trim();
    if(!name) throw Error('Enter a '+(accounts?'name.':'description.'));
    const path=(accounts?'accounts/':'transactions/')+draft.id;
    const payload=accounts?{name,provider:draft.provider || ''}:{description:name,merchant:draft.merchant || '',note:draft.note || '',expectedRevision:draft.revision};
    const changed=!accounts && ((draft.amountEdit!==undefined && draft.amountEdit!==draft.exactAmount) ||
      draft.sourceAccountId!==draft.originalSourceId || draft.destinationAccountId!==draft.originalDestinationId);
    if(draft.nativeAmount && changed)
      throw Error('Foreign amount, rate and account changes need reviewed trash and a new online entry.');
    if(draft.nativeAmount){
      await request(path,token,payload,'PATCH');
      if(refreshOffline)await refreshOffline();
      await load();return;
    }
    if(changed){
      const amount=decimal(draft.amountEdit===undefined?draft.exactAmount:draft.amountEdit);
      if(!amount) throw Error('Enter a positive amount with up to two decimal places.');
      const key=draft.editKey||randomUUID();setDraft({...draft,editKey:key});
      const applied=await mutate('edit',{...payload,clientOperationId:key,amount,
        sourceAccountId:draft.sourceAccountId,destinationAccountId:draft.destinationAccountId,
        occurredAt:draft.occurredAt},path+'/financial','PATCH');
      if(!applied){setDraft(null);return;}
    }else {
      if(!accounts && !token?.accessToken)
        throw Error('Transaction details need an online connection.');
      if(!accounts && !detailsReviewed)
        throw Error('Review the details before saving.');
      await request(path,token,payload,'PATCH');
      if(refreshOffline) await refreshOffline();
    }
    await load();
  }
  function money(value,unit=currency){return hidden?'••••••':unit+' '+value;}
  async function openRefundReview(){
    const refunds=await request('transactions/'+draft.id+'/refunds',token);
    setRefundReview({refunds,amount:'',reason:'',requestId:randomUUID(),confirmed:false});
  }
  async function postReviewedRefund(){
    const foreign=!!draft.nativeAmount;
    const quote=foreign?foreignQuote(refundReview.amount,draft.exactAmount,
      draft.exactNativeAmount||draft.nativeAmount,refundReview.refunds):null;
    const amount=foreign?quote.amount:reviewedAmount(refundReview.amount,draft.exactAmount,refundReview.refunds);
    const reason=refundReview.reason.trim();
    if(reason.length>255) throw Error('Refund reason is too long.');
    if(!refundReview.confirmed){setRefundReview({...refundReview,quote,confirmed:true});return;}
    await request('transactions/'+draft.id+'/refunds',token,
      {amount,...(foreign?{nativeAmount:quote.nativeAmount}:{}),reason,clientRequestId:refundReview.requestId});
    if(refreshOffline) await refreshOffline();
    await load(false,false);
  }
  function beginForeignReview(){
    setForeignReview({nativeAmount:draft.exactNativeAmount||String(draft.nativeAmount),
      amount:draft.exactAmount,ledgerPerNative:draft.exactLedgerPerNative||String(draft.ledgerPerNative),
      conversionDate:draft.conversionDate,accountId:draft.type==='EXPENSE'?draft.sourceAccountId:draft.destinationAccountId,
      requestId:randomUUID(),quote:null});
  }
  function editForeign(key,value){setForeignReview({...foreignReview,[key]:value,quote:null,requestId:randomUUID()});}
  async function confirmForeignReview(){
    if(!foreignReview.quote)throw Error('Review the native amount, account and manual conversion first.');
    try{await request('transactions/'+draft.id+'/foreign-financial',token,
      {...foreignReview.quote,expectedRevision:draft.revision,clientOperationId:foreignReview.requestId},'PATCH');}
    catch(error){
      if(error.status===0 || error.status>=500)
        throw Error('Foreign correction is unconfirmed. Reconnect and refresh transaction and account history before trying again.');
      throw error;
    }
    if(refreshOffline)await refreshOffline();
    await load(false,false);
  }
  const rows=(items || []).filter(r=>(accounts?r.name:[r.description,r.type,r.merchant,r.note].join(' ')).toLowerCase().includes(search.toLowerCase()));
  const financialChanged=!!draft&&!accounts&&((draft.amountEdit!==undefined&&draft.amountEdit!==draft.exactAmount)||
    draft.sourceAccountId!==draft.originalSourceId||draft.destinationAccountId!==draft.originalDestinationId);
  return <View>
    <Action label={backLabel} disabled={busy} go={close}/>
    <Text style={s.heading}>{accounts?'Manage accounts':'Transaction history'}</Text>
    {!!notice && <Text accessibilityRole="alert" style={s.muted}>{notice}</Text>}
    {draft && foreignReview ? <>
      <Text style={s.title}>Review foreign correction · {draft.description}</Text>
      <Text style={s.muted}>Original native {money(draft.exactNativeAmount||draft.nativeAmount,draft.nativeCurrency)} · reporting {money(draft.exactAmount)} · manual rate {String(draft.ledgerPerNative)} dated {draft.conversionDate}.</Text>
      <Field label={'Correct native amount · '+draft.nativeCurrency} value={foreignReview.nativeAmount} max={20}
        change={value=>editForeign('nativeAmount',value)}/>
      <Field label={'Correct reporting amount · '+currency} value={foreignReview.amount} max={20}
        change={value=>editForeign('amount',value)}/>
      <Field label={currency+' per 1 '+draft.nativeCurrency+' · explicit manual rate'} value={foreignReview.ledgerPerNative} max={28}
        change={value=>editForeign('ledgerPerNative',value)}/>
      <Field label="Manual rate date · YYYY-MM-DD" value={foreignReview.conversionDate} max={10}
        change={value=>editForeign('conversionDate',value)}/>
      <Text style={s.field}>Account · original native currency</Text>
      {accountRows.filter(a=>a.currency===draft.nativeCurrency && !a.archived && a.type!=='CREDIT_CARD').map(a=><Action
        key={a.id} label={(foreignReview.accountId===a.id?'✓ ':'')+a.name+' · '+a.currency+' '+a.balance}
        disabled={busy} go={()=>editForeign('accountId',a.id)}/>)}
      {foreignReview.quote ? <>
        <Text style={s.warning}>Confirm: reverse the old {draft.nativeCurrency} {draft.exactNativeAmount||draft.nativeAmount} movement in {accountRows.find(a=>a.id===(draft.type==='EXPENSE'?draft.sourceAccountId:draft.destinationAccountId))?.name||'the original account'}, then apply {draft.nativeCurrency} {foreignReview.quote.nativeAmount} in {accountRows.find(a=>a.id===foreignReview.quote.accountId)?.name||'the selected account'}. Reporting amount changes {currency} {draft.exactAmount} → {currency} {foreignReview.quote.amount}. Rate {foreignReview.quote.ledgerPerNative} dated {foreignReview.quote.conversionDate}. Category budgets and reports may recalculate; the transaction date stays unchanged.</Text>
        <Action label="Confirm foreign correction" disabled={busy} go={()=>run(confirmForeignReview)}/>
      </> : <Action label="Review foreign amounts and accounts" disabled={busy} go={()=>run(()=>{
        const quote=reviewForeignCorrection(draft,accountRows,currency,foreignReview);
        setForeignReview({...foreignReview,quote});
      })}/>}
      <Action label="Cancel foreign correction" disabled={busy} go={()=>setForeignReview(null)}/>
    </> : draft && refundReview ? <>
      <Text style={s.title}>Review refund · {draft.description}</Text>
      <Text style={s.muted}>Original expense {money(draft.exactAmount)} · already refunded {money(refunded(refundReview.refunds))} · remaining {money(remaining(draft.exactAmount,refundReview.refunds))}</Text>
      {!!draft.nativeAmount&&<Text style={s.muted}>Native purchase {money(draft.exactNativeAmount||draft.nativeAmount,draft.nativeCurrency)} · native remaining {money(remaining(draft.exactNativeAmount||draft.nativeAmount,refundReview.refunds.map(r=>({exactAmount:r.exactNativeAmount}))),draft.nativeCurrency)} · original manual rate {draft.ledgerPerNative} dated {draft.conversionDate}.</Text>}
      <Text style={s.muted}>A confirmed refund credits {accountRows.find(a=>a.id===draft.sourceAccountId)?.name||'the original account'} once{draft.nativeAmount?' in its native currency':''}. The reporting value uses the original purchase valuation, with the final refund taking any rounding remainder. Cash reports record it when received; category budgets correct the purchase period. Confirm only after the money has actually arrived.</Text>
      {refundReview.refunds.map(r=><Text key={r.id} style={s.muted}>{r.nativeAmount?money(r.exactNativeAmount,draft.nativeCurrency)+' · reporting ':''}{money(decimal(String(r.exactAmount||r.amount),true))} · {new Date(r.createdAt).toLocaleDateString()}{r.reason?' · '+r.reason:''}</Text>)}
      {!!refundReview.quote&&refundReview.confirmed&&<Text style={s.warning}>Confirm native credit {money(refundReview.quote.nativeAmount,draft.nativeCurrency)} · reporting refund {money(refundReview.quote.amount)} · native remaining {money(refundReview.quote.remainingNative,draft.nativeCurrency)} · reporting remaining {money(refundReview.quote.remainingLedger)}.</Text>}
      <Field label={'Refund received · '+(draft.nativeCurrency||currency)} value={refundReview.amount} max={20}
        change={amount=>setRefundReview({...refundReview,amount,confirmed:false})}/>
      <Field label="Reason (optional)" value={refundReview.reason} max={255}
        change={reason=>setRefundReview({...refundReview,reason,confirmed:false})}/>
      <Action label={refundReview.confirmed?'Confirm refund received and credit account':'Review refund amount'}
        disabled={busy||(draft.nativeAmount?
          remaining(draft.exactNativeAmount||draft.nativeAmount,refundReview.refunds.map(r=>({exactAmount:r.exactNativeAmount}))):
          remaining(draft.exactAmount,refundReview.refunds))==='0.00'}
        go={()=>run(postReviewedRefund)}/>
      <Action label="Cancel refund review" disabled={busy} go={()=>setRefundReview(null)}/>
    </> : draft && trashView ? <>
      <Text style={s.title}>{draft.description || 'Transaction'} · {draft.type}</Text>
      <Text style={s.muted}>{money(draft.exactAmount||draft.amount)} · Removed {new Date(draft.deletedAt).toLocaleDateString()}</Text>
      {!!draft.nativeAmount&&<Text style={s.muted}>Native amount · {money(draft.exactNativeAmount||draft.nativeAmount,draft.nativeCurrency)}</Text>}
      <Action label="Restore transaction" disabled={busy} go={()=>run(async()=>{
        const key=draft.restoreKey || randomUUID();setDraft({...draft,restoreKey:key});
        if(await mutate('restore',{expectedRevision:draft.revision,clientOperationId:key},
          'transactions/'+draft.id+'/restore','POST')) await load(false,true);
        else setDraft(null);
      })}/>
      <Action label="Back to list" disabled={busy} go={()=>setDraft(null)}/>
    </> : draft ? <>
      <Text style={s.muted}>{draft.type} · {money(accounts?draft.exactBalance:draft.exactAmount,accounts?draft.currency:currency)}</Text>
      {!!draft.nativeAmount&&<Text style={s.muted}>Native amount · {money(draft.exactNativeAmount||draft.nativeAmount,draft.nativeCurrency)} · manual rate {draft.ledgerPerNative} dated {draft.conversionDate}. Eligible unlinked manual entries can use an online financial correction. Trash and restore can queue offline; confirmed balances update only after sync.</Text>}
      {accounts && archived ? <Action label="Restore account" disabled={busy} go={()=>run(async()=>{
        await request('accounts/'+draft.id+'/restore',token,{});await load(false);
      })}/> : <>
        {accounts ? <><Field label="Account name" value={draft.name} change={v=>edit('name',v)} max={100}/>
          <Field label="Provider" value={draft.provider} change={v=>edit('provider',v)} max={120}/></> :
          <><Text style={s.field}>Amount · {currency}</Text><TextInput accessibilityLabel="Edit transaction amount" style={s.input}
            value={draft.amountEdit===undefined?draft.exactAmount:draft.amountEdit}
            keyboardType="decimal-pad" editable={!draft.nativeAmount} onChangeText={v=>edit('amountEdit',v)}/>
            <Text style={s.field}>{draft.type==='INCOME'?'To':'From'} account</Text>
            {accountRows.map(a=><Action key={'source'+a.id} label={(draft.type==='INCOME'?draft.destinationAccountId:draft.sourceAccountId)===a.id?'✓ '+a.name:a.name}
              disabled={busy||!!draft.nativeAmount} go={()=>edit(draft.type==='INCOME'?'destinationAccountId':'sourceAccountId',a.id)}/>)}
            {draft.type==='TRANSFER'&&<><Text style={s.field}>To account</Text>{accountRows.map(a=><Action key={'dest'+a.id}
              label={draft.destinationAccountId===a.id?'✓ '+a.name:a.name} disabled={busy}
              go={()=>edit('destinationAccountId',a.id)}/>)}</>}
            <Field label="Description" value={draft.description} change={v=>edit('description',v)} max={255}/>
            <Field label="Merchant" value={draft.merchant} change={v=>edit('merchant',v)} max={120}/>
            <Field label="Note" value={draft.note} change={v=>edit('note',v)} max={500}/></>}
        {sixth && !accounts && draft.type!=='TRANSFER' && <><Text style={s.field}>Category · {categories.find(c=>c.id===draft.categoryId)?.name || (draft.categoryId?'Archived':'Uncategorized')}</Text>
          {categories.filter(c=>c.type===draft.type && c.id!==draft.categoryId).map(c=><Action key={c.id} label={'Review '+c.name} disabled={busy} go={()=>setCategoryReview(c.id)}/>)}
          {!!draft.categoryId && <Action label="Review removing category" disabled={busy} go={()=>setCategoryReview(null)}/>}
          {categoryReview!==undefined&&<View style={s.item}>
            <Text style={s.warning}>Confirm category for {draft.description}: {categories.find(c=>c.id===draft.categoryId)?.name||'Uncategorized'} → {categories.find(c=>c.id===categoryReview)?.name||'Uncategorized'}. Amount and account balance stay unchanged; reports and budgets may change.</Text>
            <Action label="Confirm category change" disabled={busy} go={()=>run(async()=>{
              await request('transactions/'+draft.id+'/category',token,
                categoryReview===null?{expectedRevision:draft.revision}:{categoryId:categoryReview,expectedRevision:draft.revision},
                categoryReview===null?'DELETE':'PATCH');
              const latest=await request('transactions/'+draft.id,token);
              setDraft({...latest,originalSourceId:latest.sourceAccountId,originalDestinationId:latest.destinationAccountId});
              setCategoryReview(undefined);if(refreshOffline)await refreshOffline();
            })}/>
            <Action label="Cancel category change" disabled={busy} go={()=>setCategoryReview(undefined)}/>
          </View>}</>}
        {!accounts&&detailsReviewed&&!financialChanged&&<Text style={s.warning}>Confirm description: {draft.description}; merchant: {draft.merchant||'none'}; note: {draft.note||'none'}. Amount, accounts and transaction date stay unchanged. Current category: {categories.find(c=>c.id===draft.categoryId)?.name||'Uncategorized'}.</Text>}
        <Action label={accounts||financialChanged?'Save changes':detailsReviewed?'Confirm detail changes':'Review detail changes'} disabled={busy}
          go={()=>accounts||financialChanged||detailsReviewed?run(save):setDetailsReviewed(true)}/>
        {!accounts && draft.type==='EXPENSE' && draft.paymentSource==='MANUAL' &&
          <Action label="Review a received refund" disabled={busy} go={()=>run(openRefundReview)}/>}
        {!accounts && !!draft.nativeAmount && draft.paymentSource==='MANUAL' &&
          <Action label="Review foreign amount, account or rate correction" disabled={busy} go={beginForeignReview}/>}
        {!accounts&&<Action label={trashConfirm?'Confirm move to trash':'Move to trash'} disabled={busy} go={()=>{
          if(!trashConfirm){setTrashConfirm(true);return;}
          const key=draft.deleteKey||randomUUID();setDraft({...draft,deleteKey:key});
          run(async()=>{
            if(await mutate('trash',{expectedRevision:draft.revision,clientOperationId:key},
              'transactions/'+draft.id,'DELETE')) await load(false,false);
            else setDraft(null);
          });
        }}/> }
        {accounts && (Number(draft.exactBalance)===0 ? <Action label={archiveConfirm?'Confirm archive':'Archive account'} disabled={busy}
          go={()=>archiveConfirm?run(async()=>{await request('accounts/'+draft.id,token,null,'DELETE');await load();}):setArchiveConfirm(true)}/> :
          <Text style={s.muted}>Clear the remaining balance before archiving.</Text>)}
      </>}
      <Action label="Back to list" disabled={busy} go={()=>{setDraft(null);setArchiveConfirm(false);setTrashConfirm(false);}}/>
    </> : <>
      {accounts ? <Action label={archived?'Show active accounts':'Show archived accounts'} disabled={busy} go={()=>run(()=>load(!archived))}/>
        : <Action label={trashView?'Show active transactions':'Show trash (30 days)'} disabled={busy}
          go={()=>run(()=>load(false,!trashView))}/> }
      <Field label={accounts?'Find account':'Search description, type, merchant or note'} value={search} change={setSearch} max={255}/>
      {items===null ? <Action label={busy?'Loading…':'Load list'} disabled={busy} go={()=>run(()=>load())}/> :
        !rows.length ? <Text style={s.muted}>No matching {accounts?'accounts':'transactions'}.</Text> :
        rows.map(r=><Button key={r.id} label={accounts?r.name:r.description} style={s.item} disabled={busy} onPress={()=>{setDraft({...r,originalSourceId:r.sourceAccountId,originalDestinationId:r.destinationAccountId});setTrashConfirm(false);setRefundReview(null);setCategoryReview(undefined);setDetailsReviewed(false);}}>
          <Text style={s.title}>{accounts?r.name:r.description}</Text><Text style={s.muted}>{r.type} · {money(accounts?r.exactBalance:r.exactAmount||r.amount,accounts?r.currency:currency)}
          {!accounts && ' · '+new Date(trashView?r.deletedAt:r.occurredAt).toLocaleDateString()}</Text></Button>)}
    </>}
  </View>;
}
