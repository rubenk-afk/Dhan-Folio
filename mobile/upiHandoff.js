// QR payloads are data, never instructions. Keep only fields we show to the user.
function parseRecipient(raw) {
  const value=String(raw||'').trim();
  let address=value, name='';
  if(/^upi:\/\//i.test(value)) {
    const url=new URL(value);
    if(url.protocol!=='upi:' || url.hostname!=='pay' || url.username || url.password || url.hash)
      throw Error('Use a UPI payment QR payload.');
    address=url.searchParams.get('pa')||'';
    name=url.searchParams.get('pn')||'';
  }
  if(!/^[A-Za-z0-9._-]{2,80}@[A-Za-z0-9.-]{2,80}$/.test(address) || address.includes('..'))
    throw Error('Enter a valid UPI ID or payment QR text.');
  return {address,name:name.slice(0,80)};
}
function paymentUrl(recipient,amount) {
  if(!/^(?:[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount)) throw Error('Enter a positive INR amount.');
  const params=new URLSearchParams({pa:recipient.address,pn:recipient.name||recipient.address,am:amount,cu:'INR'});
  return 'upi://pay?'+params.toString();
}
module.exports={parseRecipient,paymentUrl};
