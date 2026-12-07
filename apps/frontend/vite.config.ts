import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import tailwindcss from '@tailwindcss/vite';
import { VitePWA } from 'vite-plugin-pwa';

// Backend :8082, Keycloak :8090 (Dev). Siehe README/Runbook.
export default defineConfig({
  plugins: [
    vue(),
    tailwindcss(),
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: false, // Anmeldung in src/lib/pwaUpdates.ts – mit regelmäßiger Suche nach neuen Versionen
      includeAssets: ['favicon.svg', 'apple-touch-icon.png'],
      workbox: {
        // /auth/ und /api/ dürfen NICHT vom Service-Worker bedient werden
        // (sonst fängt der SW den Keycloak-Login-Redirect ab -> endloser Reload).
        navigateFallbackDenylist: [/^\/auth\//, /^\/api\//, /^\/actuator\//],
        // Push (#28): die Mitteilungen zeigt der eigene Service-Worker (`public/sw-push.js`), der hier nur eingebunden wird
        importScripts: ['/sw-push.js', '/sw-share.js'],
        globIgnores: ['sw-push.js', 'sw-share.js'],
      },
      manifest: {
        name: 'Vacation Planner',
        short_name: 'Vacation',
        description: 'Urlaub planen – gemeinsam, mit Sparplan.',
        theme_color: '#f2f2f7',
        background_color: '#f4eee3', // Startbildschirm unter Android: Farbe der Icon-Kachel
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
        icons: [
          { src: 'pwa-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'pwa-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'pwa-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
    }),
  ],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: 'http://localhost:8082', changeOrigin: true },
    },
  },
});
