/* MIDOSIS: service worker. Guarda la app para que abra sin internet y muestra los avisos de la familia. */
const VERSION = 'midosis-v25';
const ARCHIVOS = [
  './',
  './index.html',
  './manifest.webmanifest',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './icons/icon-maskable-512.png',
  './icons/apple-touch-icon.png',
  './icons/favicon-32.png',
  './fonts/manrope-latin-wght-normal.woff2',
  './fonts/sora-latin-wght-normal.woff2',
  './fonts/dm-sans-latin-wght-normal.woff2',
  './fonts/fraunces-latin-wght-normal.woff2',
  './fonts/jetbrains-mono-latin-wght-normal.woff2',
  './vendor/firebase-app-compat.js',
  './vendor/firebase-messaging-compat.js'
];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(VERSION).then((c) => c.addAll(ARCHIVOS)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== VERSION).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;
  // Datos (cualquier pedido con parámetros, como la planilla) nunca salen de la caché
  if (url.search) return;

  // Páginas: primero red (para recibir actualizaciones), si no hay internet usa lo guardado.
  // v14: solo la app (index.html) se guarda como app; cualquier otra página se guarda con su propio nombre.
  if (req.mode === 'navigate') {
    const esApp = /\/(index\.html)?$/.test(url.pathname);
    e.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok) {
            const copia = res.clone();
            caches.open(VERSION).then((c) => c.put(esApp ? './index.html' : req, copia));
          }
          return res;
        })
        .catch(() => (esApp ? caches.match('./index.html') : caches.match(req).then((h) => h || caches.match('./index.html'))))
    );
    return;
  }

  // Resto (íconos, tipografías, lector de Excel): primero lo guardado
  e.respondWith(
    caches.match(req).then((hit) => hit || fetch(req).then((res) => {
      if (res.ok) {
        const copia = res.clone();
        caches.open(VERSION).then((c) => c.put(req, copia));
      }
      return res;
    }))
  );
});

/* ---------- Avisos (Firebase Cloud Messaging, mensajes de datos) ---------- */
// Arma el aviso a partir de los datos que manda la planilla. Se prueba aparte, sin navegador.
function armarAviso(raw) {
  let d = {};
  if (raw && typeof raw === 'object') d = (raw.data && typeof raw.data === 'object') ? raw.data : (raw.notification || raw);
  const hipo = d.hipo === '1' || d.tipo === 'hipo' || d.tipo === 'hipo15';
  const urgente = hipo || d.tipo === 'grasa2' || (d.tipo === 'glu' && (d.sub === 'baja' || d.sub === 'sinDatos')); // v14: segunda dosis por grasa · v23: glucosa baja o sin datos
  return {
    titulo: String(d.titulo || d.title || 'MIDOSIS'),
    opciones: {
      body: String(d.cuerpo || d.body || 'Hay un registro nuevo.'),
      icon: 'icons/icon-192.png',
      badge: 'icons/favicon-32.png',
      tag: String(d.tag || 'midosis'),
      renotify: true,
      requireInteraction: urgente,
      vibrate: urgente ? [900, 250, 900, 250, 900, 250, 1500] : [300, 120, 300],
      timestamp: Date.now(),
      data: { url: './', d: d }
    },
    datos: d
  };
}

self.addEventListener('push', (e) => {
  let raw = {};
  try { raw = e.data ? e.data.json() : {}; } catch (err) { raw = { data: { cuerpo: e.data ? e.data.text() : '' } }; }
  const a = armarAviso(raw);
  // Primero se muestra el aviso; después, si MIDOSIS está abierta, se actualiza al instante (y arranca la cuenta de HIPO)
  const avisar = (mostrado) => self.clients.matchAll({ type: 'window', includeUncontrolled: true })
    .then((cs) => cs.forEach((c) => c.postMessage({ midosis: 'aviso', datos: a.datos, mostrado: mostrado === true, error: mostrado === true ? '' : String(mostrado) })));
  e.waitUntil(self.registration.showNotification(a.titulo, a.opciones).then(() => avisar(true), (err) => avisar(err)));
});

self.addEventListener('notificationclick', (e) => {
  const datos = (e.notification.data && e.notification.data.d) || {};
  e.notification.close();
  e.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((cs) => {
      for (const c of cs) { if ('focus' in c) { c.postMessage({ midosis: 'abrir', datos }); return c.focus(); } }
      return self.clients.openWindow('./');
    })
  );
});
