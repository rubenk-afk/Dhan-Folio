import React,{useEffect,useState} from 'react';
import {View,Platform,Share} from 'react-native';
import {Text,TextInput,useTheme,Button} from './ui';
import {request} from './api';
import statement from './statementCsv';
import {decimal} from './money';
import {randomUUID} from 'expo-crypto';
import * as DocumentPicker from 'expo-document-picker';
import {File} from 'expo-file-system';
import {readPickedStatement} from './statementFile';

export default function StatementReview({token,run,busy,close,hidden}){
  const {s,spread}=useTheme();
  const [accounts,setAccounts]=useState([]),[transactions,setTransactions]=useState([]),[categories,setCategories]=useState([]);
  const [account,setAccount]=useState(null),[input,setInput]=useState(''),[rows,setRows]=useState(null),[message,setMessage]=useState('');
  const [review,setReview]=useState(null),[selected,setSelected]=useState({}),[categoryByLine,setCategoryByLine]=useState({});
  const [matchReview,setMatchReview]=useState(null);
  const [unmatchReview,setUnmatchReview]=useState(null),[unmatchNote,setUnmatchNote]=useState('');
  const [columns,setColumns]=useState(null),[mapping,setMapping]=useState(null),[mappedPreview,setMappedPreview]=useState(null);
  const [fileName,setFileName]=useState(null);
  const [actual,setActual]=useState(''),[note,setNote]=useState(''),[balanceReview,setBalanceReview]=useState(null);
  useEffect(()=>{if(!hidden)run(async()=>{const [a,t,c]=await Promise.all([request('accounts',token),request('transactions',token),request('categories',token)]);
    setAccounts(a);setTransactions(t);setCategories(c);setAccount(a[0]?.id??null);});},[hidden]);
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  function clearReview(){setRows(null);setReview(null);setSelected({});setCategoryByLine({});setMatchReview(null);setUnmatchReview(null);setUnmatchNote('');setMessage('');}
  async function chooseFile(){
    const picked=await DocumentPicker.getDocumentAsync({type:'*/*',multiple:false,copyToCacheDirectory:true,base64:false});
    if(picked.canceled)return;
    clearReview();setColumns(null);setMapping(null);setMappedPreview(null);setFileName(null);setInput('');
    const selected=await readPickedStatement(picked,{web:Platform.OS==='web',NativeFile:File});
    setInput(selected.text);setFileName(selected.name);
    setMessage(selected.name+' loaded locally ('+selected.inspected.count+' row(s)). Review the columns before comparing. Nothing has been sent.');
  }
  function beginMapping(){
    const inspected=statement.inspect(input);
    const standard=inspected.headers.map(value=>value.toLowerCase()).join('|')==='date|description|debit|credit';
    setColumns(inspected);setMapping(standard?{amountMode:'SEPARATE',date:0,description:1,debit:2,credit:3}:
      {amountMode:null,date:null,description:null,debit:null,credit:null,amount:null,direction:null,negativeMeans:null,markerPair:null});
    setMappedPreview(null);clearReview();
  }
  function previewMapping(){
    if(account==null)throw Error('Choose an account.');
    if(!mapping?.amountMode)throw Error('Choose the amount layout printed on the statement.');
    const mapped=statement.toReviewRows(input,mapping);
    setMappedPreview({input,account,mapping:{...mapping},rows:mapped});
    clearReview();
  }
  async function preview(){
    if(!mappedPreview || mappedPreview.input!==input || mappedPreview.account!==account ||
        JSON.stringify(mappedPreview.mapping)!==JSON.stringify(mapping))
      throw Error('Review the column mapping again before comparing.');
    const result=await request('statements/review',token,{accountId:account,rows:statement.toReviewRows(input,mapping)});
    setReview(result);setRows(result.rows);setSelected({});setCategoryByLine({});setMatchReview(null);setUnmatchReview(null);setUnmatchNote('');
    setMessage('Server review only. Select unmatched rows below; nothing has been posted.');
  }
  async function postSelected(){
    if(!review)throw Error('Compare the statement again.');
    const selections=rows.filter(r=>selected[r.line]).map(r=>({line:r.line,type:r.type,categoryId:categoryByLine[r.line]??null}));
    if(!selections.length)throw Error('Select at least one unmatched row.');
    const result=await request('statements/confirm',token,{reviewToken:review.reviewToken,selections});
    const [a,t]=await Promise.all([request('accounts',token),request('transactions',token)]);
    setAccounts(a);setTransactions(t);
    setRows(rows.map(r=>selected[r.line]?{...r,status:'ALREADY_POSTED'}:r));
    setReview(null);setSelected({});setCategoryByLine({});
    setMessage(result.posted.length+' selected row'+(result.posted.length===1?'':'s')+' recorded. Compare again for current matches.');
  }
  async function matchExisting(){
    if(!review || !matchReview)throw Error('Compare the statement and review one existing entry first.');
    const result=await request(matchReview.relink?'statements/relink':'statements/match',token,{reviewToken:review.reviewToken,
      line:matchReview.line,transactionId:matchReview.transactionId,expectedRevision:matchReview.revision,
      ...(matchReview.relink?{requestId:matchReview.requestId}:{})});
    setRows(rows.map(r=>r.line===matchReview.line?{...r,status:'ALREADY_MATCHED',relinked:!!matchReview.relink}:r));
    setReview(null);setSelected({});setMatchReview(null);
    setMessage('Statement row '+(matchReview.relink?'relinked':'matched')+' to existing entry #'+result.transactionId+'. The account balance was not changed. Compare again for other rows.');
  }
  async function unmatchExisting(){
    if(!review || !unmatchReview || !unmatchNote.trim())throw Error('Review one matched row and explain the correction first.');
    const result=await request('statements/unmatch',token,{reviewToken:review.reviewToken,
      line:unmatchReview.line,transactionId:unmatchReview.transactionId,
      expectedRevision:unmatchReview.revision,requestId:unmatchReview.requestId,note:unmatchNote.trim()});
    setRows(rows.map(r=>r.line===unmatchReview.line?{...r,status:'UNLINKED_REVIEW_REQUIRED'}:r));
    setReview(null);setSelected({});setUnmatchReview(null);setUnmatchNote('');
    setMessage('Link to entry #'+result.transactionId+' undone. The bank row remains blocked from posting and its history is retained. Compare again before taking any further action.');
  }
  async function exportCsv(){
    if(account==null)throw Error('Choose an account.');
    const csv=statement.exportLedger(transactions,account);
    if(Platform.OS!=='web'){await Share.share({message:csv,title:'Dhan Folio ledger CSV'});return;}
    const url=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}));
    const link=document.createElement('a');link.href=url;link.download='Dhan-Folio-ledger-'+account+'.csv';
    document.body.appendChild(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
  }
  async function reviewBalance(){
    const amount=decimal(actual,true);
    if(account==null || !amount)throw Error('Choose an account and enter a valid nonnegative bank balance.');
    if(note.length>255)throw Error('Keep the reconciliation note under 256 characters.');
    const fresh=await request('accounts',token);setAccounts(fresh);
    const selected=fresh.find(a=>a.id===account);
    if(!selected || selected.archived || selected.type==='CREDIT_CARD')throw Error('Choose an active supported account.');
    if(amount===selected.balance)throw Error('The ledger already equals the balance you entered.');
    setBalanceReview({accountId:account,accountName:selected.name,currency:selected.currency,
      expectedBalance:selected.balance,actualBalance:amount,note:note.trim(),requestId:randomUUID()});
  }
  async function confirmBalance(){
    const review=balanceReview;if(!review)return;
    await request('accounts/'+review.accountId+'/reconciliations',token,{
      requestId:review.requestId,expectedBalance:review.expectedBalance,
      actualBalance:review.actualBalance,note:review.note});
    setAccounts(await request('accounts',token));setBalanceReview(null);setActual('');setNote('');
    setMessage('Account balance adjusted and added to reconciliation history. Statement rows were not posted.');
  }
  if(hidden)return <View>{action('Back to Profile',close)}<Text style={s.heading}>Compare statement CSV</Text>
    <Text style={s.muted}>Show amounts on the dashboard before comparing or exporting financial data.</Text></View>;
  return <View>{action('Back to Profile',close)}
    <Text style={s.heading}>Compare statement CSV</Text>
    <Text style={s.muted}>Choose a UTF-8 CSV file up to 1 MB or paste up to 500 statement rows. Review separate debit and credit columns, one signed amount, or an amount with a direction marker. Choose YYYY-MM-DD or DD/MM/YYYY for the whole file. Amounts use two decimal places. Comparing is read-only. Explicitly match a unique possible entry without moving cash, or select unmatched rows to post.</Text>
    <Text style={s.field}>Account</Text>
    {accounts.map(a=><View key={a.id}>{action((a.id===account?'✓ ':'')+a.name+' · '+a.currency+' · '+a.balance,()=>{setAccount(a.id);clearReview();setMappedPreview(null);setBalanceReview(null);})}</View>)}
    <Text style={s.field}>Statement CSV</Text>
    {action('Choose CSV file',()=>run(chooseFile))}
    {!!fileName&&<Text style={s.muted}>Selected file · {fileName}</Text>}
    <TextInput accessibilityLabel="Statement CSV" multiline style={[s.input,{minHeight:130,textAlignVertical:'top'}]}
      value={input} maxLength={1_000_000} onChangeText={v=>{setInput(v);setFileName(null);setColumns(null);setMapping(null);setMappedPreview(null);clearReview();}} placeholder={'date,description,debit,credit\n2026-01-15,Sample shop,12.50,'}/>
    {action('Review CSV columns',()=>run(beginMapping))}
    {columns&&<View style={s.item}>
      <Text style={s.title}>Map {columns.count} row(s) · {accounts.find(a=>a.id===account)?.name||'choose an account'}</Text>
      <Text style={s.muted}>Choose each column explicitly. Debit is money leaving this account; credit is money entering it. Extra columns are ignored only after your review.</Text>
      <Text style={s.field}>Amount layout · choose what this statement uses</Text>
      {action((mapping?.amountMode==='SEPARATE'?'✓ ':'')+'Separate debit and credit columns',()=>{
        setMapping(previous=>({...previous,amountMode:'SEPARATE'}));setMappedPreview(null);clearReview();})}
      {action((mapping?.amountMode==='SIGNED'?'✓ ':'')+'One signed amount column',()=>{
        setMapping(previous=>({...previous,amountMode:'SIGNED'}));setMappedPreview(null);clearReview();})}
      {action((mapping?.amountMode==='MARKER'?'✓ ':'')+'Amount and direction marker columns',()=>{
        setMapping(previous=>({...previous,amountMode:'MARKER'}));setMappedPreview(null);clearReview();})}
      <Text style={s.field}>Date format · choose the format printed on your statement</Text>
      {['YYYY-MM-DD','DD/MM/YYYY'].map(format=><View key={format}>{action(
        ((mapping?.dateFormat??'YYYY-MM-DD')===format?'✓ ':'')+format+(format==='DD/MM/YYYY'?' · 31/12/2026':' · 2026-12-31'),
        ()=>{setMapping(previous=>({...previous,dateFormat:format}));setMappedPreview(null);clearReview();})}</View>)}
      {(mapping?.amountMode==='SIGNED'?['date','description','amount']:
        mapping?.amountMode==='MARKER'?['date','description','amount','direction']:
        ['date','description','debit','credit']).map(role=><View key={role} style={s.item}>
        <Text style={s.field}>{role.toUpperCase()} · {mapping?.[role]==null?'choose a column':columns.headers[mapping[role]]+' (#'+(mapping[role]+1)+')'}</Text>
        {columns.headers.map((name,index)=><View key={index}>{action((mapping?.[role]===index?'✓ ':'')+'Column '+(index+1)+' · '+name,
          ()=>{setMapping(previous=>({...previous,[role]:index}));setMappedPreview(null);clearReview();})}</View>)}
      </View>)}
      {mapping?.amountMode==='SIGNED'&&<View style={s.item}>
        <Text style={s.field}>Negative amount means · choose from this bank statement</Text>
        {['DEBIT','CREDIT'].map(side=><View key={side}>{action((mapping.negativeMeans===side?'✓ ':'')+
          (side==='DEBIT'?'Negative means money leaving this account':'Negative means money entering this account'),
          ()=>{setMapping(previous=>({...previous,negativeMeans:side}));setMappedPreview(null);clearReview();})}</View>)}
        <Text style={s.muted}>Positive amounts mean the opposite side. Check several example rows below before comparing. A wrong sign choice can reverse income and expenses.</Text>
      </View>}
      {mapping?.amountMode==='MARKER'&&<View style={s.item}>
        <Text style={s.field}>Printed direction labels · first means debit, second means credit</Text>
        {['DR/CR','CR/DR','DEBIT/CREDIT','CREDIT/DEBIT'].map(pair=><View key={pair}>{action(
          (mapping.markerPair===pair?'✓ ':'')+pair.split('/')[0]+' is money out · '+pair.split('/')[1]+' is money in',
          ()=>{setMapping(previous=>({...previous,markerPair:pair}));setMappedPreview(null);clearReview();})}</View>)}
        <Text style={s.muted}>Only the exact chosen labels are accepted, ignoring letter case and outer spaces. Check debit and credit examples in the preview.</Text>
      </View>}
      {action('Preview mapped rows',()=>run(previewMapping))}
    </View>}
    {mappedPreview&&<View style={s.item}>
      <Text style={s.title}>Review dates and amounts · dates shown as YYYY-MM-DD</Text>
      {mappedPreview.rows.slice(0,3).map((row,index)=><Text key={index} style={s.muted}>
        {row.date} · {row.description} · {row.debit?'debit '+row.debit:'credit '+row.credit}
      </Text>)}
      <Text style={s.muted}>{mappedPreview.rows.length} row(s) validated locally. No statement rows have been posted.</Text>
      {action('Confirm mapping and compare on server',()=>run(preview))}
    </View>}
    {action(Platform.OS==='web'?'Download ledger CSV':'Share ledger CSV',()=>run(exportCsv))}
    {!!message&&<Text style={s.muted}>{message}</Text>}
    {rows&&<><Text style={s.section}>Review · {rows.length} rows</Text>
      {rows.map(r=><View key={r.line} style={s.item}><View style={spread}><Text style={[s.title,{flex:1}]}>{r.date} · {r.description}</Text>
        <Text>{r.side==='DEBIT'?'−':'+'}{r.amount} · {r.status.replaceAll('_',' ').toLowerCase()}</Text></View>
        <Text style={s.muted}>{r.type} · {review?.accountName||accounts.find(a=>a.id===account)?.name} · {review?.currency||accounts.find(a=>a.id===account)?.currency}</Text>
        {review && r.status==='POSSIBLE_MATCH' && r.candidateTransactionId && <>
          <Text style={s.muted}>Possible ledger entry #{r.candidateTransactionId} · {r.candidateDescription||'No description'} · revision {r.candidateRevision}. The bank's wording may differ; check the real account before linking.</Text>
          {action('Review match to existing entry #'+r.candidateTransactionId,()=>{setSelected({});setUnmatchReview(null);setMatchReview({line:r.line,
            transactionId:r.candidateTransactionId,revision:r.candidateRevision,date:r.date,side:r.side,
            amount:r.amount,description:r.description,ledgerDescription:r.candidateDescription});})}
        </>}
        {review && r.status==='ALREADY_MATCHED' && r.candidateTransactionId && <>
          <Text style={s.muted}>Linked entry #{r.candidateTransactionId} · {r.candidateDescription||'No description'} · revision {r.candidateRevision}</Text>
          {r.relinked?<Text style={s.muted}>This row was relinked once. Its first undo remains in history; another undo is unavailable in this preview.</Text>:
          action('Review undo of match #'+r.candidateTransactionId,()=>{setSelected({});setMatchReview(null);setUnmatchNote('');
            setUnmatchReview({line:r.line,transactionId:r.candidateTransactionId,revision:r.candidateRevision,
              date:r.date,side:r.side,amount:r.amount,description:r.description,
              ledgerDescription:r.candidateDescription,requestId:randomUUID()});})}
        </>}
        {review && r.status==='UNLINKED_REVIEW_REQUIRED' && <Text style={s.warning}>
          This bank row was unlinked earlier. Its fingerprint remains blocked from posting.
          {r.candidateTransactionId?' One unique current ledger candidate is #'+r.candidateTransactionId+
            ' · '+(r.candidateDescription||'No description')+' · revision '+r.candidateRevision+
            '. Review it against the bank record before relinking.':
            ' No unique eligible ledger candidate is available for review.'}
        </Text>}
        {review && r.status==='UNLINKED_REVIEW_REQUIRED' && r.candidateTransactionId &&
          action('Review relink to entry #'+r.candidateTransactionId,()=>{setSelected({});setUnmatchReview(null);
            setMatchReview({line:r.line,transactionId:r.candidateTransactionId,revision:r.candidateRevision,
              date:r.date,side:r.side,amount:r.amount,description:r.description,
              ledgerDescription:r.candidateDescription,relink:true,requestId:randomUUID()});})}
        {review && r.status==='UNMATCHED' && <>
          {action(selected[r.line]?'✓ Selected for posting':'Select this unmatched row',()=>{setMatchReview(null);setUnmatchReview(null);setSelected(previous=>({...previous,[r.line]:!previous[r.line]}));})}
          {selected[r.line] && <><Text style={s.field}>Category · {r.type}</Text>
            {action(categoryByLine[r.line]==null?'✓ No category':'No category',()=>setCategoryByLine(previous=>({...previous,[r.line]:null})))}
            {categories.filter(c=>c.type===r.type && !c.archived).map(c=>
              <View key={c.id}>{action((categoryByLine[r.line]===c.id?'✓ ':'')+c.name,()=>setCategoryByLine(previous=>({...previous,[r.line]:c.id})))}</View>)}</>}
        </>}
      </View>)}
      <Text style={s.muted}>A possible match is not proof of bank settlement. Previously matched, ambiguous and posted rows cannot be posted here. Transfers require separate manual review.</Text>
      {review && matchReview && <View style={s.item}>
        <Text style={s.title}>{matchReview.relink?'Confirm one reviewed relink':'Confirm one existing match'}</Text>
        <Text style={s.muted}>Bank row {matchReview.line}: {matchReview.date} · {matchReview.description} · {matchReview.side} {matchReview.amount}</Text>
        <Text style={s.muted}>Existing ledger entry #{matchReview.transactionId}: {matchReview.ledgerDescription||'No description'}</Text>
        <Text style={s.warning}>Confirm only after checking the bank and ledger. {matchReview.relink?
          'The original match and undo remain in history. This preview permits one relink; it cannot be undone a second time yet. ':
          'This saves the row fingerprint and prevents duplicate import. '}No account balance changes.</Text>
        {action(matchReview.relink?'Confirm relink without posting':'Confirm match without posting',()=>run(matchExisting))}
      </View>}
      {review && unmatchReview && <View style={s.item}>
        <Text style={s.title}>Review undo of statement match</Text>
        <Text style={s.muted}>Bank row {unmatchReview.line}: {unmatchReview.date} · {unmatchReview.description} · {unmatchReview.side} {unmatchReview.amount}</Text>
        <Text style={s.muted}>Previously linked entry #{unmatchReview.transactionId}: {unmatchReview.ledgerDescription||'No description'}</Text>
        <TextInput accessibilityLabel="Reason for undoing statement match" style={s.input} value={unmatchNote}
          onChangeText={setUnmatchNote} maxLength={255} placeholder="Why is this link incorrect?"/>
        <Text style={s.warning}>Undo removes only the classification. It does not delete the entry, move money or release this bank row for automatic posting. The original fingerprint, transaction ID and your reason stay in history.</Text>
        {action('Confirm undo without moving cash',()=>run(unmatchExisting),!unmatchNote.trim())}
      </View>}
      {review && Object.values(selected).filter(Boolean).length>0 && <View style={s.item}>
        <Text style={s.title}>Confirm {Object.values(selected).filter(Boolean).length} selected row(s)</Text>
        <Text style={s.warning}>These entries will change the selected account balance. The server rechecks duplicates and available funds; the whole selection succeeds or none is posted.</Text>
        {action('Confirm selected rows as transactions',()=>run(postSelected))}
      </View>}
    </>}
    <Text style={s.heading}>Bank balance reconciliation</Text>
    <Text style={s.muted}>Enter the actual cleared balance shown by your bank for the selected account. This creates one explicit balance adjustment and history record; it does not import CSV rows or prove settlement.</Text>
    <TextInput accessibilityLabel="Actual bank balance" style={s.input} keyboardType="decimal-pad" value={actual}
      onChangeText={v=>{setActual(v);setBalanceReview(null);}} placeholder="Actual cleared balance"/>
    <TextInput accessibilityLabel="Reconciliation note" style={s.input} value={note} maxLength={255}
      onChangeText={v=>{setNote(v);setBalanceReview(null);}} placeholder="Optional statement date or note"/>
    {action('Review balance adjustment',()=>run(reviewBalance))}
    {balanceReview&&<View style={s.item}>
      <Text style={s.title}>Review · {balanceReview.accountName}</Text>
      <Text style={s.muted}>Ledger balance · {balanceReview.currency} {balanceReview.expectedBalance}</Text>
      <Text style={s.muted}>Bank balance entered · {balanceReview.currency} {balanceReview.actualBalance}</Text>
      <Text style={s.warning}>Only confirm after checking the bank. If the ledger changes before confirmation, the server rejects this adjustment.</Text>
      {action('Confirm balance adjustment',()=>run(confirmBalance))}
    </View>}
  </View>;
}
