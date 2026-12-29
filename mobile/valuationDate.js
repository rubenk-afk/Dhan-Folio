function kolkataToday(date=new Date()){
  const parts=Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'})
    .formatToParts(date);
  const value=type=>parts.find(part=>part.type===type).value;
  return value('year')+'-'+value('month')+'-'+value('day');
}
module.exports={kolkataToday};
