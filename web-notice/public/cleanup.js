/*
 * Limpieza local al abrir la página de retirada: desregistra el service worker
 * anterior y elimina las cachés y el catálogo guardado en este navegador.
 */
(() => {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker
      .getRegistrations()
      .then((registrations) => Promise.all(registrations.map((registration) => registration.unregister())))
      .catch(() => {});
  }

  if ('caches' in window) {
    caches
      .keys()
      .then((keys) => Promise.all(keys.map((key) => caches.delete(key))))
      .catch(() => {});
  }

  try {
    indexedDB.deleteDatabase('openrtve');
  } catch {
    // Algunos navegadores bloquean IndexedDB en modo privado.
  }
})();
