const cacheName = 'radio-fm-shell-v7';
const base = new URL('./', self.location);
self.addEventListener('install', event => event.waitUntil((async () => {
  const cache = await caches.open(cacheName);
  await cache.addAll(['./','index.html','stations.json','style.css','hls-title.js','app.js','manifest.webmanifest','icons/radio-192.png','icons/radio-512.png']);
  const stations = await (await cache.match('stations.json')).json();
  await cache.addAll(stations.map(s => 'logos/' + s.id + '.png'));
  await self.skipWaiting();
})()));
self.addEventListener('activate', event => event.waitUntil((async () => {
  for (const key of await caches.keys()) if (key.startsWith('radio-fm-shell-') && key !== cacheName) await caches.delete(key);
  await self.clients.claim();
})()));
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET' || !event.request.url.startsWith(base.href)) return;
  event.respondWith((async () => {
    const cache = await caches.open(cacheName);
    return await cache.match(event.request) || await fetch(event.request);
  })());
});
