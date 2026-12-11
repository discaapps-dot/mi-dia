// Service worker de Mi Día:
// 1. Guarda la app para que abra sin internet. Con internet siempre usa la versión nueva.
// 2. Guarda los pictogramas y las librerías ya usados.
// 3. Permite mostrar notificaciones en Android desde el navegador.
const CACHE = 'midia-v1';
const CORE = ['./', 'index.html', 'styles.css', 'firebase-config.js', 'native.js', 'app.js', 'icon.svg', 'manifest.webmanifest'];
const STATIC_HOSTS = ['static.arasaac.org', 'fonts.googleapis.com', 'fonts.gstatic.com', 'www.gstatic.com', 'cdnjs.cloudflare.com'];

self.addEventListener('install', e => {
  self.skipWaiting();
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(CORE.map(u => new Request(u, { cache: 'reload' })))));
});
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const k of await caches.keys()) if (k !== CACHE) await caches.delete(k);
  await self.clients.claim();
})()));

// Archivos propios: primero la red (sin la copia de 10 minutos del navegador);
// si no hay internet o tarda demasiado, lo guardado.
async function networkFirst(req) {
  const cache = await caches.open(CACHE);
  const key = new URL(req.url);
  key.search = '';
  const saved = () => cache.match(key.href);
  const net = fetch(key.href, { cache: 'no-cache' }).then(res => {
    if (res.ok) cache.put(key.href, res.clone());
    return res;
  });
  net.catch(() => {});
  try {
    const slow = new Promise((_, no) => setTimeout(() => no(new Error('lento')), 5000));
    return await Promise.race([net, slow]);
  } catch {
    return (await saved()) || net;
  }
}

async function cacheFirst(req) {
  const cache = await caches.open(CACHE);
  const hit = await cache.match(req.url);
  if (hit) return hit;
  const res = await fetch(req.url, { mode: 'cors', credentials: 'omit' });
  if (res.ok) cache.put(req.url, res.clone());
  return res;
}

self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET') return;
  const url = new URL(e.request.url);
  if (url.origin === location.origin) e.respondWith(networkFirst(e.request));
  else if (STATIC_HOSTS.includes(url.hostname)) e.respondWith(cacheFirst(e.request));
});

self.addEventListener('notificationclick', e => {
  e.notification.close();
  e.waitUntil((async () => {
    const all = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    if (all.length) return all[0].focus();
    return self.clients.openWindow('./');
  })());
});
