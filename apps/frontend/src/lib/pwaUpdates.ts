import { registerSW } from 'virtual:pwa-register';

// Neue Versionen ohne Neustart der App: Die PWA fragt stündlich und jedes Mal, wenn sie wieder in den Vordergrund
// kommt, nach einem neuen Service Worker. Mit „autoUpdate“ übernimmt er sofort und die Seite lädt einmal neu –
// meist genau beim Zurückkehren in die App, also bevor man etwas eingibt.

export const CHECK_EVERY_MS = 60 * 60 * 1000;

export function watchForUpdates(): void {
  if (!('serviceWorker' in navigator)) return;
  registerSW({
    immediate: true,
    onRegisteredSW(_url, registration) {
      if (!registration) return;
      const check = () => {
        if (navigator.onLine && !registration.installing) void registration.update().catch(() => undefined);
      };
      setInterval(check, CHECK_EVERY_MS);
      document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') check();
      });
    },
  });
}
