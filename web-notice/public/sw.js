/*
 * Service worker de retirada de OpenRTVE.
 * Sustituye al service worker anterior en navegadores y PWAs instaladas para borrar
 * las cachés locales (app e imágenes de RTVE), eliminar el catálogo de IndexedDB,
 * desregistrarse y mostrar la página de aviso.
 */
self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      try {
        const keys = await caches.keys();
        await Promise.all(keys.map((key) => caches.delete(key)));
      } catch {
        // Ignorar errores de Cache Storage.
      }

      try {
        indexedDB.deleteDatabase('openrtve');
      } catch {
        // Ignorar si IndexedDB no está disponible.
      }

      try {
        await self.registration.unregister();
      } catch {
        // Ignorar errores al desregistrar.
      }

      try {
        const clients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
        for (const client of clients) {
          client.navigate(client.url).catch(() => {});
        }
      } catch {
        // Ignorar si el navegador no permite recargar el cliente.
      }
    })(),
  );
});
