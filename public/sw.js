const CACHE_NAME = 'avance-wtg-pwa-v65';
const MAP_TILE_CACHE_NAME = 'avance-map-tiles-v1';
const APP_SHELL = [
  '/',
  '/index.html',
  '/styles.css',
  '/manifest.webmanifest',
  '/icons/icon.svg',
  '/icons/apple-touch-icon.png',
  '/icons/icon-192.png',
  '/icons/icon-512.png',
  '/assets/aistudio/Screenshot_20261215_225822_App_Tester_1_eb2ccd9e.jpg',
  '/js/firebase-config.js',
  '/js/models.js',
  '/js/bitacora-models.js',
  '/js/hoist-report.js',
  '/js/backup.js',
  '/js/xlsx-exporter.js',
  '/js/bitacora-excel.js',
  '/js/repair-excel.js',
  '/js/inventory-excel.js',
  '/js/inventory-excel-export.js',
  '/js/expense-report-excel.js',
  '/js/expense-advance-excel.js',
  '/js/expense-demo.js',
  '/js/outbox-dispatch.js',
  '/js/gps-zone-map.js',
  '/js/attendance-gps-map.js',
  '/js/repository.js',
  '/js/ui-helpers.js',
  '/js/views-consumables.js',
  '/js/views-expense-advances.js',
  '/js/views-expense-demo.js',
  '/js/views-expenses.js',
  '/js/views-inventory-modals.js',
  '/js/views-inventory.js',
  '/js/views-projects.js',
  '/js/views-bitacora.js',
  '/js/views-attendance-map.js',
  '/js/views-attendance.js',
  '/js/views-profiles.js',
  '/js/app.js',
];

const CDN_SHELL = [
  'https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js',
  'https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js',
  'https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js',
  'https://www.gstatic.com/firebasejs/10.14.1/firebase-storage.js',
];

function isImmutableFirebaseCdn(url) {
  return (
    (url.origin === 'https://www.gstatic.com' && url.pathname.startsWith('/firebasejs/')) ||
    url.origin === 'https://fonts.gstatic.com'
  );
}

function fetchWithTimeout(req, timeoutMs = 2500) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  return fetch(req, { signal: controller.signal }).finally(() => clearTimeout(timer));
}

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then(async (cache) => {
      await cache.addAll(APP_SHELL).catch(() => {});
      await Promise.all(
        CDN_SHELL.map((u) =>
          fetch(u, { mode: 'cors' })
            .then((res) => (res && res.ok ? cache.put(u, res) : null))
            .catch(() => {})
        )
      );
    })
  );
});

self.addEventListener('message', (event) => {
  if (event.data?.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((k) => k !== CACHE_NAME && k !== MAP_TILE_CACHE_NAME)
            .map((k) => caches.delete(k))
        )
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);

  // 1. Versioned Firebase SDK modules & Google Font files: cache-first for 100% offline cold start
  if (isImmutableFirebaseCdn(url)) {
    event.respondWith(
      caches.open(CACHE_NAME).then(async (cache) => {
        const cached = await cache.match(req);
        if (cached) return cached;
        const res = await fetch(req);
        if (res && res.ok) {
          cache.put(req, res.clone()).catch(() => {});
        }
        return res;
      })
    );
    return;
  }

  // 2. Google Fonts stylesheet: network with fast fallback to cache / empty stylesheet offline
  if (url.origin === 'https://fonts.googleapis.com') {
    event.respondWith(
      fetchWithTimeout(req, 1800)
        .then((res) => {
          if (res && res.ok) {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(req, clone)).catch(() => {});
          }
          return res;
        })
        .catch(async () => {
          const cached = await caches.match(req);
          return (
            cached ||
            new Response('', {
              status: 200,
              headers: { 'Content-Type': 'text/css; charset=utf-8' },
            })
          );
        })
    );
    return;
  }

  if (url.origin !== self.location.origin) return;
  if (url.pathname.startsWith('/api/')) return;

  // 3. Same-origin app shell: network-first with 2.5s timeout fallback to cache (prevents lie-fi hangs)
  event.respondWith(
    fetchWithTimeout(req, 2500)
      .then((res) => {
        if (res && res.status === 200) {
          const clone = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, clone)).catch(() => {});
        }
        return res;
      })
      .catch(async () => {
        const cached =
          (await caches.match(req)) ||
          (await caches.match(req, { ignoreSearch: true }));
        if (cached) return cached;
        if (req.mode === 'navigate') {
          return (await caches.match('/index.html')) || (await caches.match('/'));
        }
        return Response.error();
      })
  );
});
