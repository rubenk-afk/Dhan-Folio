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
function inspect(text){
  const rows=cells(text.replace(/^\uFEFF/,''));
  if(rows.length<2 || rows[0].length<3 || rows[0].length>20 || rows.length>501 ||
      rows[0].some(value=>!value.trim() || value.length>100))
    throw Error('Use a CSV header with 3 to 20 named columns and 1 to 500 rows.');
  return {headers:rows[0].map(value=>value.trim()),count:rows.length-1};
}
function columns(text,mapping){
  const rows=cells(text.replace(/^\uFEFF/,''));
  if(!mapping){
    if(!rows.length || rows[0].map(v=>v.trim().toLowerCase()).join('|')!==header.join('|'))
      throw Error('Expected columns: date,description,debit,credit.');
    return rows.slice(1);
  }
  inspect(text);
  const signed=mapping.amountMode==='SIGNED',marked=mapping.amountMode==='MARKER';
  if(mapping.amountMode && !['SEPARATE','SIGNED','MARKER'].includes(mapping.amountMode))
    throw Error('Choose separate debit and credit, signed amount, or amount plus direction marker.');
  const roles=signed?['date','description','amount']:marked?['date','description','amount','direction']:header;
  const positions=roles.map(role=>mapping[role]);
  if(positions.some(index=>!Number.isInteger(index) || index<0 || index>=rows[0].length) ||
      new Set(positions).size!==positions.length)
    throw Error(signed?'Choose three different columns for date, description and signed amount.':
      marked?'Choose four different columns for date, description, amount and direction marker.':
      'Choose four different columns for date, description, debit and credit.');
  if(signed && !['DEBIT','CREDIT'].includes(mapping.negativeMeans))
    throw Error('Choose what a negative amount means for this account.');
  if(marked && !['DR/CR','CR/DR','DEBIT/CREDIT','CREDIT/DEBIT'].includes(mapping.markerPair))
    throw Error('Choose which printed direction marker means debit and credit.');
  return rows.slice(1).map((row,i)=>{
    if(row.length!==rows[0].length)throw Error('Row '+(i+2)+' has a different number of columns.');
    if(!signed && !marked)return positions.map(index=>row[index]);
    if(marked){
      const [date,description,rawAmount,rawDirection]=positions.map(index=>row[index]);
      const amount=rawAmount.trim(),direction=rawDirection.trim().toUpperCase();
      const [debitMarker,creditMarker]=mapping.markerPair.split('/');
      if(direction!==debitMarker && direction!==creditMarker)
        throw Error('Unknown direction marker on row '+(i+2)+'. Use only the reviewed debit and credit labels.');
      if(exact(amount)==='0')throw Error('Zero amount on row '+(i+2)+'.');
      return [date,description,direction===debitMarker?amount:'',direction===creditMarker?amount:''];
    }
    const [date,description,rawAmount]=positions.map(index=>row[index]);
    const value=rawAmount.trim();
    if(!/^-?(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(value))
      throw Error('Invalid signed amount on row '+(i+2)+'. Use a plain number with at most two decimals.');
    const negative=value.startsWith('-'),amount=negative?value.slice(1):value;
    if(exact(amount)==='0')throw Error('Zero amount on row '+(i+2)+'.');
    const debit=negative=== (mapping.negativeMeans==='DEBIT');
    return [date,description,debit?amount:'',debit?'':amount];
  });
}
function parse(text,mapping){
  const rows=columns(text,mapping);
  return rows.map((r,i)=>{
    if(r.length!==4)throw Error('Row '+(i+2)+' must have four columns.');
    const [rawDate,description,debit,credit]=r.map(v=>v.trim());
    const format=mapping?.dateFormat??'YYYY-MM-DD';
    let date=rawDate;
    if(format==='DD/MM/YYYY'){
      const match=/^(\d{2})\/(\d{2})\/(\d{4})$/.exec(rawDate);
      if(!match)throw Error('Invalid date on row '+(i+2)+'. Expected DD/MM/YYYY.');
      date=match[3]+'-'+match[2]+'-'+match[1];
    }else if(format!=='YYYY-MM-DD')throw Error('Select a supported date format.');
    const d=new Date(date+'T00:00:00Z');
    if(!/^\d{4}-\d{2}-\d{2}$/.test(date) || date.startsWith('0000-') || !Number.isFinite(+d) || d.toISOString().slice(0,10)!==date)
      throw Error('Invalid date on row '+(i+2)+'. Check the calendar date and '+format+' format.');
    if(!description || description.length>255)throw Error('Invalid description on row '+(i+2)+'.');
    if(Boolean(debit)===Boolean(credit))throw Error('Enter either debit or credit on row '+(i+2)+'.');
    const cents=exact(debit||credit);if(cents==='0')throw Error('Zero amount on row '+(i+2)+'.');
    return {date,description,debit:debit||'',credit:credit||'',cents,direction:debit?'debit':'credit'};
  });
}
function toReviewRows(text,mapping){
  return parse(text,mapping).map(row=>({date:row.date,description:row.description,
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
module.exports={inspect,parse,toReviewRows,compare,exportLedger};
