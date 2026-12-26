/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import tailwindcss from '@tailwindcss/vite';
import { VitePWA } from 'vite-plugin-pwa';
import type { Plugin } from 'vite';

// Build-Kennung (Update erzwingen): steckt im Code und in /version.json. Weicht die Datei vom laufenden Code ab,
// räumt die App Caches und Service Worker ab und lädt neu (src/lib/versionCheck.ts).
const BUILD_ID = process.env.BUILD_ID || process.env.GITHUB_SHA || new Date().toISOString();

function versionFile(): Plugin {
  return {
    name: 'vp-version-file',
    apply: 'build',
    generateBundle() {
      this.emitFile({ type: 'asset', fileName: 'version.json', source: JSON.stringify({ version: BUILD_ID }) });
    },
  };
}

// Backend :8082, Keycloak :8090 (Dev). Siehe README/Runbook.
export default defineConfig({
  define: { __APP_VERSION__: JSON.stringify(BUILD_ID) },
  plugins: [
    // Absolute Pfade (/favicon.svg) bleiben Verweise auf public/, kein Import – so laufen auch Tests der App.
    vue({ template: { transformAssetUrls: { includeAbsolute: false } } }),
    tailwindcss(),
    versionFile(),
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: false, // Anmeldung in src/lib/pwaUpdates.ts – mit regelmäßiger Suche nach neuen Versionen
      includeAssets: ['favicon.svg', 'apple-touch-icon.png'],
      workbox: {
        // /auth/ und /api/ dürfen NICHT vom Service-Worker bedient werden
        // (sonst fängt der SW den Keycloak-Login-Redirect ab -> endloser Reload).
        // Push (#28): die Mitteilungen zeigt der eigene Service-Worker (`public/sw-push.js`), der hier nur eingebunden wird
        importScripts: ['/sw-push.js', '/sw-share.js'],
        // version.json nie aus dem Cache: sonst sieht die App eine neue Version nicht
        globIgnores: ['sw-push.js', 'sw-share.js', 'version.json'],
        navigateFallbackDenylist: [/^\/auth\//, /^\/api\//, /^\/actuator\//, /^\/version\.json$/],
      },
      manifest: {
        name: 'Vacation Planner',
        short_name: 'Vacation',
        description: 'Urlaub planen – gemeinsam, mit Sparplan.',
        // Bewusst leer: Android färbt mit dieser einen Farbe die Leiste unter der App, auch im Dunkelmodus. Ohne sie folgt
        // die Leiste dem Handy. Die Statusleiste oben färbt <meta name="theme-color"> (index.html), getrennt für hell und dunkel.
        theme_color: undefined,
        background_color: '#ff6a4d', // Startbildschirm unter Android: Grund des App-Symbols und des Startbilds (index.html)
        lang: 'de',
        display: 'standalone',
        start_url: '/',
        // Buchung importieren (#114): Bestätigungen aus Mail, Dateien oder Fotos an die App teilen (public/sw-share.js)
        share_target: {
          action: '/share-target',
          method: 'POST',
          enctype: 'multipart/form-data',
          params: {
            title: 'title',
            text: 'text',
            url: 'url',
            files: [{ name: 'file', accept: ['application/pdf', 'image/*', 'text/plain', 'text/html', 'message/rfc822', '.pdf', '.eml'] }],
          },
        },
        // Neues Aussehen heißt neuer Dateiname: Chrome erkennt ein geändertes Symbol installierter Apps nur an der Adresse
        icons: [
          { src: 'app-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'app-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'app-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
    }),
  ],
  // Testabdeckung: Untergrenzen, damit sie nicht unbemerkt sinkt. Bootstrap (main.ts) und Testhilfen zählen nicht.
  test: {
    coverage: {
      provider: 'v8',
      include: ['src/**'],
      exclude: ['src/test/**', '**/*.test.ts', 'src/main.ts', 'src/env.d.ts'],
      reporter: ['text-summary'],
      thresholds: { lines: 80, statements: 78, functions: 72, branches: 72 },
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': { target: 'http://localhost:8082', changeOrigin: true },
    },
  },
});
