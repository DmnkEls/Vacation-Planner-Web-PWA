// Push-Mitteilungen (#28): wird vom erzeugten Service Worker per `importScripts` eingebunden (vite.config.ts).
// Der Text kommt verschlüsselt vom Push-Dienst und ist hier bereits entschlüsselt – das Backend hat ihn mit den
// Schlüsseln der Anmeldung verschlüsselt (RFC 8291). Wir zeigen ihn nur und öffnen bei einem Klick die Reise.
self.addEventListener('push', (event) => {
  let data = {};
  try {
    data = event.data ? (typeof event.data.json === 'function' ? event.data.json() : JSON.parse(event.data)) : {};
  } catch {
    data = {};
  }
  const title = typeof data.title === 'string' && data.title ? data.title : 'Vacation Planner';
  const options = {
    body: typeof data.body === 'string' ? data.body : '',
    tag: typeof data.tag === 'string' && data.tag ? data.tag : 'vacation-planner',
    icon: '/app-192.png',
    badge: '/badge-96.png', // Statusleiste: Android nimmt davon nur die Form, deshalb einfarbig auf durchsichtigem Grund
    data: { url: typeof data.url === 'string' && data.url.startsWith('/') ? data.url : '/' },
  };
  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const url = (event.notification.data && event.notification.data.url) || '/';
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((list) => {
      for (const client of list) {
        if ('focus' in client) {
          client.navigate(url).catch(() => undefined);
          return client.focus();
        }
      }
      return self.clients.openWindow(url);
    }),
  );
});
