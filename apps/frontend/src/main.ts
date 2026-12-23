import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import router from './router';
import { initKeycloak } from './auth/keycloak';
import { config } from './config';
import { api, cachedMe, initStorage, startWithoutSession } from './api/client';
import { useAuthStore } from './stores/auth';
import { useMeStore } from './stores/me';
import './style.css';
import { watchForUpdates } from './lib/pwaUpdates';
import { enforceLatestVersion } from './lib/versionCheck';
import { startErrorReports } from './lib/errorReports';
import { installSheetHistory } from './lib/sheetStack';

watchForUpdates();
enforceLatestVersion(); // greift auch, wenn der Service Worker (z. B. iOS) das Update verschläft

// Startbild aus index.html: läuft per CSS ab (gut 2 s) und wird danach entfernt
const splash = document.getElementById('vp-splash');
if (splash && navigator.webdriver) {
  splash.remove(); // automatisierte Tests und Screenshots ohne Startbild
} else if (splash) {
  splash.addEventListener('animationend', (e) => { if (e.target === splash) splash.remove(); });
  setTimeout(() => splash.remove(), 2500);
}

async function bootstrap() {
  const app = createApp(App);
  // Fehlerberichte (ADR-0027) laufen nebenher an und halten den Start nicht auf
  void startErrorReports(app, router, api.clientConfig);
  const pinia = createPinia();
  app.use(pinia);

  // Cache und Warteschlange liegen in IndexedDB (#76) – erst laden, dann entscheiden (Offline-Start braucht /me)
  await initStorage();
  const auth = useAuthStore();
  // Offline-Start (#73): ohne Netz würde check-sso auf die (nicht erreichbare) Anmeldeseite umleiten.
  // Gibt es einen zuletzt geladenen Nutzer, startet die App aus dem Cache und meldet sich später an.
  const startOffline = async () => {
    startWithoutSession();
    auth.offlineMode = true;
    auth.setAuthenticated(true);
    auth.username = cachedMe()?.displayName ?? null;
    await useMeStore().load(); // liest aus dem Cache
  };

  if (!config.mock && !navigator.onLine && cachedMe()) {
    await startOffline();
  } else {
    try {
      const ok = await initKeycloak();
      auth.setAuthenticated(ok);
      if (ok) await useMeStore().load();
    } catch (e) {
      if (!config.mock && cachedMe()) {
        console.warn('Keycloak nicht erreichbar – Start aus dem Cache:', e);
        await startOffline();
      } else {
        console.warn('Keycloak-Init fehlgeschlagen:', e);
        auth.setAuthenticated(false);
        auth.initError = true;
      }
    }
  }

  installSheetHistory(router);
  app.use(router);
  app.mount('#app');
}

bootstrap();
