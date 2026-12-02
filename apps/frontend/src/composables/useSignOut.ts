import { ref } from 'vue';
import { logout } from '../auth/keycloak';
import { clearOfflineData, offline } from '../api/client';

// Gemeinsamer Zustand: „Abmelden“ steht unter „Mehr“ (#84), die Rückfrage (#75) zeigt App.vue.
const confirming = ref(false);
const signingOut = ref(false);

/** Abmelden: Wartendes zuerst senden; was dann noch wartet, ginge verloren – dann nachfragen (#75). */
export function useSignOut() {
  async function signOut() {
    if (offline.pending.value.length) {
      signingOut.value = true;
      try {
        await offline.flush();
      } finally {
        signingOut.value = false;
      }
      if (offline.pending.value.length) {
        confirming.value = true;
        return;
      }
    }
    signOutNow();
  }

  function signOutNow() {
    confirming.value = false;
    clearOfflineData(); // Cache und Warteschlange gehören zum Nutzer
    logout();
  }

  return { confirming, signingOut, signOut, signOutNow };
}
