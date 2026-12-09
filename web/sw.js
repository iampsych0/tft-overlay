// Keeps the app's own files available offline; shows the cached copy at once
// and refreshes it in the background (new item data appears on the next open).
const CACHE = 'tft-helper-v1';
const FILES = ['./', 'index.html', 'items.html', 'items-data.js', 'manifest.webmanifest',
  'icons/icon-192.png', 'icons/items.png', 'icons/smeech.png', 'icons/artifacts.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== location.origin) return;
  e.respondWith(caches.open(CACHE).then(async c => {
    const cached = await c.match(e.request);
    const fresh = fetch(e.request)
      .then(r => { if (r.ok) c.put(e.request, r.clone()); return r; })
      .catch(() => cached);
    return cached || fresh;
  }));
});
