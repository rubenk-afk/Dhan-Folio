function publicApi(value) {
  let url;
  try {url=new URL(value);} catch {throw Error('Set EXPO_PUBLIC_API_URL to the public HTTPS backend origin.');}
  if(url.protocol!=='https:' || !url.hostname.includes('.') || url.username || url.password ||
      url.pathname!=='/' || url.search || url.hash || url.hostname==='localhost' ||
      url.hostname.endsWith('.localhost') || /^\d+\.\d+\.\d+\.\d+$/.test(url.hostname))
    throw Error('EXPO_PUBLIC_API_URL must be an HTTPS DNS origin without credentials, /api, query or fragment.');
  return url.origin;
}
module.exports={publicApi};
