import React,{useEffect,useState} from 'react';
import {View} from 'react-native';
import {Text,TextInput,useTheme} from './ui';
import {Button,s,} from './ui';
import {request} from './api';

function Action({label,go,disabled}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <Button label={label} disabled={disabled} style={s.link} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
}
function Field({label,value,change,max}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <><Text style={s.field}>{label}</Text><TextInput accessibilityLabel={label} style={s.input} value={value || ''}
    maxLength={max} onChangeText={change}/></>;
}
export default function LedgerManager({initial,token,currency,hidden,run,busy,close,backLabel='Back to dashboard'}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const accounts=initial==='Accounts';
  const [categories,setCategories]=useState([]);
  const sixth=['6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
  const [items,setItems]=useState(null);
  const [draft,setDraft]=useState(null);
  const [archived,setArchived]=useState(false);
  const [search,setSearch]=useState('');
  const [archiveConfirm,setArchiveConfirm]=useState(false);
  async function load(showArchived=archived) {
    const path=accounts?(showArchived?'accounts/archived':'accounts'):'transactions';
    const rows=await request(path,token);
    if(sixth && !accounts) setCategories(await request('categories',token));
    setItems(rows);setArchived(showArchived);setDraft(null);setArchiveConfirm(false);
  }
  useEffect(()=>{run(()=>load(false));},[]);
  function edit(key,value){setDraft({...draft,[key]:value});}
  async function save(){
    const name=(accounts?draft.name:draft.description).trim();
    if(!name) throw Error('Enter a '+(accounts?'name.':'description.'));
    const path=(accounts?'accounts/':'transactions/')+draft.id;
    const payload=accounts?{name,provider:draft.provider || ''}:{description:name,merchant:draft.merchant || '',note:draft.note || ''};
    await request(path,token,payload,'PATCH');
    await load();
  }
  function money(value){return hidden?'••••••':currency+' '+value;}
  const rows=(items || []).filter(r=>(accounts?r.name:[r.description,r.type,r.merchant,r.note].join(' ')).toLowerCase().includes(search.toLowerCase()));
  return <View>
    <Action label={backLabel} disabled={busy} go={close}/>
    <Text style={s.heading}>{accounts?'Manage accounts':'Transaction history'}</Text>
    {draft ? <>
      <Text style={s.muted}>{draft.type} · {money(accounts?draft.exactBalance:draft.exactAmount)}</Text>
      {accounts && archived ? <Action label="Restore account" disabled={busy} go={()=>run(async()=>{
        await request('accounts/'+draft.id+'/restore',token,{});await load(false);
      })}/> : <>
        {accounts ? <><Field label="Account name" value={draft.name} change={v=>edit('name',v)} max={100}/>
          <Field label="Provider" value={draft.provider} change={v=>edit('provider',v)} max={120}/></> :
          <><Field label="Description" value={draft.description} change={v=>edit('description',v)} max={255}/>
            <Field label="Merchant" value={draft.merchant} change={v=>edit('merchant',v)} max={120}/>
            <Field label="Note" value={draft.note} change={v=>edit('note',v)} max={500}/></>}
        {sixth && !accounts && draft.type!=='TRANSFER' && <><Text style={s.field}>Category · {categories.find(c=>c.id===draft.categoryId)?.name || (draft.categoryId?'Archived':'Uncategorized')}</Text>
          {categories.filter(c=>c.type===draft.type && c.id!==draft.categoryId).map(c=><Action key={c.id} label={'Assign '+c.name} disabled={busy} go={()=>run(async()=>{
            await request('transactions/'+draft.id+'/category',token,{categoryId:c.id},'PATCH');edit('categoryId',c.id);
          })}/>)}
          {!!draft.categoryId && <Action label="Remove category" disabled={busy} go={()=>run(async()=>{
            await request('transactions/'+draft.id+'/category',token,null,'DELETE');edit('categoryId',null);
          })}/>}</>}
        <Action label="Save changes" disabled={busy} go={()=>run(save)}/>
        {accounts && (Number(draft.exactBalance)===0 ? <Action label={archiveConfirm?'Confirm archive':'Archive account'} disabled={busy}
          go={()=>archiveConfirm?run(async()=>{await request('accounts/'+draft.id,token,null,'DELETE');await load();}):setArchiveConfirm(true)}/> :
          <Text style={s.muted}>Clear the remaining balance before archiving.</Text>)}
      </>}
      <Action label="Back to list" disabled={busy} go={()=>{setDraft(null);setArchiveConfirm(false);}}/>
    </> : <>
      {accounts && <Action label={archived?'Show active accounts':'Show archived accounts'} disabled={busy} go={()=>run(()=>load(!archived))}/>}
      <Field label={accounts?'Find account':'Search description, type, merchant or note'} value={search} change={setSearch} max={255}/>
      {items===null ? <Action label={busy?'Loading…':'Load list'} disabled={busy} go={()=>run(()=>load())}/> :
        !rows.length ? <Text style={s.muted}>No matching {accounts?'accounts':'transactions'}.</Text> :
        rows.map(r=><Button key={r.id} label={accounts?r.name:r.description} style={s.item} disabled={busy} onPress={()=>setDraft({...r})}>
          <Text style={s.title}>{accounts?r.name:r.description}</Text><Text style={s.muted}>{r.type} · {money(accounts?r.exactBalance:r.exactAmount)}
          {!accounts && ' · '+new Date(r.occurredAt).toLocaleDateString()}</Text></Button>)}
    </>}
  </View>;
}
