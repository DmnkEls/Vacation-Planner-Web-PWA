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
      includeAssets: ['favicon.svg', 'apple-touch-icon.png'],
      workbox: {
        // /auth/ und /api/ dürfen NICHT vom Service-Worker bedient werden
        // (sonst fängt der SW den Keycloak-Login-Redirect ab -> endloser Reload).
        navigateFallbackDenylist: [/^\/auth\//, /^\/api\//, /^\/actuator\//],
        // Push (#28): die Mitteilungen zeigt der eigene Service-Worker (`public/sw-push.js`), der hier nur eingebunden wird
        importScripts: ['/sw-push.js'],
        globIgnores: ['sw-push.js'],
      },
      manifest: {
        name: 'Vacation Planner',
        short_name: 'Vacation',
        description: 'Urlaub planen – gemeinsam, mit Sparplan.',
        theme_color: '#f2f2f7',
        background_color: '#f2f2f7',
        lang: 'de',
        display: 'standalone',
        start_url: '/',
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
