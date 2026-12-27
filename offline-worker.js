// The launcher fills the asset list from the exported app. API calls are never cached.
const CACHE='dhan-offline-__VERSION__';
const ASSETS=__ASSETS__;
self.addEventListener('install',event=>event.waitUntil(
  caches.open(CACHE).then(cache=>cache.addAll(ASSETS)).then(()=>self.skipWaiting())));
self.addEventListener('activate',event=>event.waitUntil(
  caches.keys().then(keys=>Promise.all(keys.filter(k=>k.startsWith('dhan-offline-') && k!==CACHE).map(k=>caches.delete(k))))
    .then(()=>self.clients.claim())));
self.addEventListener('fetch',event=>{
  const url=new URL(event.request.url);
  if(event.request.method!=='GET' || url.origin!==self.location.origin) return;
  const path=url.pathname==='/'?'/index.html':url.pathname;
  if(!ASSETS.includes(path)) return;
  event.respondWith(fetch(event.request).catch(()=>caches.open(CACHE).then(cache=>cache.match(path))));
});
