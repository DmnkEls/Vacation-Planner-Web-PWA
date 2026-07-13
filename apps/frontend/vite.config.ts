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
      includeAssets: ['favicon.svg'],
      workbox: {
        // /auth/ und /api/ dürfen NICHT vom Service-Worker bedient werden
        // (sonst fängt der SW den Keycloak-Login-Redirect ab -> endloser Reload).
        navigateFallbackDenylist: [/^\/auth\//, /^\/api\//, /^\/actuator\//],
      },
      manifest: {
        name: 'Vacation Planner',
        short_name: 'Vacation',
        description: 'Urlaub planen – gemeinsam, mit Sparplan.',
        theme_color: '#0f766e',
        background_color: '#0b1220',
        display: 'standalone',
        start_url: '/',
        icons: [],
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
