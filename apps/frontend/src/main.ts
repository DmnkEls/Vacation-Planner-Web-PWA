import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import router from './router';
import { initKeycloak } from './auth/keycloak';
import { useAuthStore } from './stores/auth';
import { useMeStore } from './stores/me';
import './style.css';

async function bootstrap() {
  const app = createApp(App);
  const pinia = createPinia();
  app.use(pinia);

  try {
    const ok = await initKeycloak();
    useAuthStore().setAuthenticated(ok);
    if (ok) await useMeStore().load();
  } catch (e) {
    console.warn('Keycloak-Init fehlgeschlagen (Dev-Modus gesetzt):', e);
    useAuthStore().setAuthenticated(false);
    useAuthStore().initError = true;
  }

  app.use(router);
  app.mount('#app');
}

bootstrap();
