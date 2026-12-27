export function monthNow(){
  const parts=new Intl.DateTimeFormat('en-US',{year:'numeric',month:'numeric',timeZone:'Asia/Kolkata'}).formatToParts(new Date());
  return Number(parts.find(p=>p.type==='year').value)*12+Number(parts.find(p=>p.type==='month').value)-1;
}
