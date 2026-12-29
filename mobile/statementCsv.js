const header=['date','description','debit','credit'];
function cells(text){
  if(typeof text!=='string' || text.length>1_000_000) throw Error('CSV must be text under 1 MB.');
  const rows=[];let row=[],cell='',quoted=false,closed=false;
  for(let i=0;i<text.length;i++){
    const c=text[i];
    if(quoted){if(c==='"' && text[i+1]==='"'){cell+='"';i++;}else if(c==='"'){quoted=false;closed=true;}else cell+=c;continue;}
    if(c==='"'){if(cell || closed)throw Error('Invalid CSV quote.');quoted=true;continue;}
    if(c===','){row.push(cell);cell='';closed=false;continue;}
    if(c==='\n' || c==='\r'){
      if(c==='\r' && text[i+1]==='\n')i++;
      row.push(cell);if(row.some(v=>v.trim()))rows.push(row);
      if(rows.length>5001)throw Error('Use a statement with at most 5,000 rows.');
      row=[];cell='';closed=false;continue;
    }
    if(closed)throw Error('Invalid CSV text after a quote.');
    cell+=c;
  }
  if(quoted)throw Error('Unclosed CSV quote.');
  row.push(cell);if(row.some(v=>v.trim()))rows.push(row);
  return rows;
}
function exact(value){
  if(!/^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(value))throw Error('Use nonnegative amounts with at most two decimals.');
  const [whole,part='']=value.split('.');return (whole+(part+'00').slice(0,2)).replace(/^0+(?=\d)/,'');
}
function parse(text){
  const rows=cells(text.replace(/^\uFEFF/,''));
  if(!rows.length || rows[0].map(v=>v.trim().toLowerCase()).join('|')!==header.join('|'))
    throw Error('Expected columns: date,description,debit,credit.');
  return rows.slice(1).map((r,i)=>{
    if(r.length!==4)throw Error('Row '+(i+2)+' must have four columns.');
    const [date,description,debit,credit]=r.map(v=>v.trim());
    const d=new Date(date+'T00:00:00Z');
    if(!/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isFinite(+d) || d.toISOString().slice(0,10)!==date)
      throw Error('Invalid date on row '+(i+2)+'.');
    if(!description || description.length>255)throw Error('Invalid description on row '+(i+2)+'.');
    if(Boolean(debit)===Boolean(credit))throw Error('Enter either debit or credit on row '+(i+2)+'.');
    const cents=exact(debit||credit);if(cents==='0')throw Error('Zero amount on row '+(i+2)+'.');
    return {date,description,debit:debit||'',credit:credit||'',cents,direction:debit?'debit':'credit'};
  });
}
function toReviewRows(text){
  return parse(text).map(row=>({date:row.date,description:row.description,
    ...(row.debit?{debit:row.debit}:{credit:row.credit})}));
}
function ledgerSide(t,accountId){
  const debit=t.sourceAccountId===accountId,credit=t.destinationAccountId===accountId;
  if(debit===credit)return null;
  return debit?'debit':'credit';
}
function localDate(value){return new Date(new Date(value).getTime()+330*60_000).toISOString().slice(0,10);}
function compare(rows,transactions,accountId){
  const used=new Set(),seen=new Set();
  return rows.map((row,i)=>{
    const key=[row.date,row.direction,row.cents,row.description.toLowerCase()].join('|');
    const duplicate=seen.has(key);seen.add(key);
    if(duplicate)return {...row,line:i+2,status:'duplicate'};
    const candidates=transactions.filter(t=>!used.has(t.id) && ledgerSide(t,accountId)===row.direction &&
      localDate(t.occurredAt)===row.date && exact(t.exactAmount)===row.cents);
    if(candidates.length===1){used.add(candidates[0].id);return {...row,line:i+2,status:'possible match',transactionId:candidates[0].id};}
    return {...row,line:i+2,status:candidates.length?'ambiguous':'unmatched'};
  });
}
function escape(value){
  let s=String(value??'');if(/^[\s]*[=+@-]/.test(s))s="'"+s;
  return '"'+s.replace(/"/g,'""')+'"';
}
function exportLedger(transactions,accountId){
  const rows=transactions.filter(t=>ledgerSide(t,accountId)).map(t=>{
    const side=ledgerSide(t,accountId);return [localDate(t.occurredAt),t.description||'',side==='debit'?t.exactAmount:'',side==='credit'?t.exactAmount:''];
  });
  return [header.join(','),...rows.map(row=>row.map(escape).join(','))].join('\r\n')+'\r\n';
}
module.exports={parse,toReviewRows,compare,exportLedger};
