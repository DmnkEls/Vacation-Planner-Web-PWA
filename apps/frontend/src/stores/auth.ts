import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { getKeycloak } from '../auth/keycloak';

export const useAuthStore = defineStore('auth', () => {
  const authenticated = ref(false);
  const username = ref<string | null>(null);
  // true, wenn Keycloak nicht erreichbar war (Login-Seite zeigt dann einen Hinweis)
  const initError = ref(false);
  // true nach einem Offline-Start aus dem Cache (#73): lesen und vormerken ja, senden erst nach der Anmeldung
  const offlineMode = ref(false);

  function setAuthenticated(value: boolean) {
    authenticated.value = value;
    const kc = getKeycloak();
    username.value = (kc.tokenParsed as { preferred_username?: string } | undefined)?.preferred_username ?? null;
  }

  const isAuthenticated = computed(() => authenticated.value);

  return { authenticated, isAuthenticated, username, initError, offlineMode, setAuthenticated };
});
