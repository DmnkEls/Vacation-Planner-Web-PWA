<script setup lang="ts">
import { ref } from 'vue';
import { RouterView } from 'vue-router';
import { useAuthStore } from './stores/auth';
import { login, logout } from './auth/keycloak';
import { useSessionStore } from './stores/session';
import Sheet from './components/Sheet.vue';
import InfoTip from './components/InfoTip.vue';
import { clearOfflineData, networkOnline, offline } from './api/client';

const auth = useAuthStore();
const session = useSessionStore();
const showFailed = ref(false);
const confirmSignOut = ref(false);
const signingOut = ref(false);

/** Ungesendete Änderungen erst senden; was dann noch wartet, ginge beim Abmelden verloren (#75). */
async function signOut() {
  if (offline.pending.value.length) {
    signingOut.value = true;
    try {
      await offline.flush();
    } finally {
      signingOut.value = false;
    }
    if (offline.pending.value.length) {
      confirmSignOut.value = true;
      return;
    }
  }
  signOutNow();
}

function signOutNow() {
  confirmSignOut.value = false;
  clearOfflineData(); // Cache und Warteschlange gehören zum Nutzer
  logout();
}

const pendingText = (n: number) => `${n} Änderung${n === 1 ? '' : 'en'}`;
</script>

<template>
  <div class="min-h-dvh">
    <!-- Navigationsleiste mit Material-Effekt -->
    <header class="bar sticky top-0 z-10">
      <div class="mx-auto flex h-14 max-w-2xl items-center justify-between px-4">
        <div class="flex items-center gap-2">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <path d="M12 2.5c3.6 0 6.5 2.9 6.5 6.5 0 4.6-6.5 12.5-6.5 12.5S5.5 13.6 5.5 9c0-3.6 2.9-6.5 6.5-6.5Z"
                  stroke="currentColor" class="text-accent" stroke-width="1.6" />
            <circle cx="12" cy="9" r="2.2" class="fill-accent" />
          </svg>
          <span class="text-[1.0625rem] font-semibold tracking-tight">Vacation Planner</span>
        </div>
        <button v-if="auth.isAuthenticated" class="btn-plain" :disabled="signingOut" @click="signOut">Abmelden</button>
      </div>
    </header>

    <!-- Offline-/Sync-Status -->
    <div v-if="!offline.online.value || offline.pending.value.length || offline.failed.value.length" class="mx-auto max-w-2xl px-4 pt-3">
      <!-- Status-Text in einer eigenen Live-Region; der Info-Kreis steht daneben, damit Screenreader beim Öffnen
           nicht die Erklärung als Statusmeldung vorlesen (Review zu PR #54). -->
      <!-- Offline gestartet (#73), inzwischen wieder Netz: Anmeldung nachholen, dann wird gesendet -->
      <div v-if="auth.offlineMode && networkOnline" class="flex flex-wrap items-center gap-x-3 gap-y-2 rounded-xl bg-fill px-4 py-2.5 text-[0.875rem]">
        <span role="status" class="min-w-0 flex-1">
          <span class="font-semibold">Wieder online.</span>
          <span class="text-muted"> Melde dich an, damit deine Änderungen gesendet werden<span v-if="offline.pending.value.length"> ({{ offline.pending.value.length }} wartend)</span>.</span>
        </span>
        <button class="btn btn-primary" @click="login()">Anmelden</button>
      </div>
      <div v-else-if="!offline.online.value" class="flex flex-wrap items-center gap-x-1.5 rounded-xl bg-fill px-4 py-2.5 text-[0.875rem]">
        <span role="status" class="min-w-0">
          <span class="font-semibold">Offline.</span>
          <span class="text-muted"> Änderungen werden gesendet, sobald du wieder online bist<span v-if="offline.pending.value.length"> ({{ offline.pending.value.length }} wartend)</span>.</span>
        </span>
        <InfoTip term="offlinePending" />
      </div>
      <div v-else-if="offline.pending.value.length" class="flex flex-wrap items-center gap-x-1.5 rounded-xl bg-fill px-4 py-2.5 text-[0.875rem] text-muted">
        <span role="status" class="min-w-0">Synchronisiere {{ offline.pending.value.length }} Änderung{{ offline.pending.value.length === 1 ? '' : 'en' }} …</span>
        <InfoTip term="offlinePending" />
      </div>
      <div v-if="offline.failed.value.length" class="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1">
        <button class="min-w-0 flex-1 rounded-xl bg-danger/15 px-4 py-2.5 text-left text-[0.875rem] font-semibold text-danger" @click="showFailed = true">
          {{ offline.failed.value.length }} Änderung{{ offline.failed.value.length === 1 ? '' : 'en' }} konnte{{ offline.failed.value.length === 1 ? '' : 'n' }} nicht übernommen werden
        </button>
        <InfoTip term="offlineFailed" />
      </div>
    </div>

    <main class="mx-auto max-w-2xl px-4 pb-[calc(3rem+var(--safe-bottom))] pt-6">
      <RouterView />
    </main>

    <Sheet v-if="showFailed" title="Nicht übernommen" @close="showFailed = false">
      <p class="mt-1 text-[0.9375rem] text-muted">Diese Änderungen hat der Server abgelehnt, zum Beispiel weil sich Rechte geändert haben oder der Trip gelöscht wurde.</p>
      <ul class="group mt-3">
        <li v-for="f in offline.failed.value" :key="f.id" class="row">
          <div class="min-w-0 flex-1"><p class="truncate">{{ f.label }}</p><p class="row-sub">{{ f.error }}</p></div>
        </li>
      </ul>
      <button class="btn btn-primary btn-block mt-4" @click="offline.dismissFailed(); showFailed = false">Verstanden</button>
    </Sheet>

    <Sheet v-if="confirmSignOut" title="Noch nicht gesendet" @close="confirmSignOut = false">
      <p class="mt-1 text-[0.9375rem] text-muted">
        {{ pendingText(offline.pending.value.length) }} {{ offline.pending.value.length === 1 ? 'ist' : 'sind' }} noch nicht beim Server angekommen.
        Wenn du dich jetzt abmeldest, {{ offline.pending.value.length === 1 ? 'geht sie' : 'gehen sie' }} verloren.
      </p>
      <button class="btn btn-primary btn-block mt-5" @click="confirmSignOut = false">Angemeldet bleiben</button>
      <button class="btn btn-block mt-2 text-danger" @click="signOutNow">Trotzdem abmelden</button>
    </Sheet>

    <Sheet v-if="session.expired" title="Sitzung abgelaufen" @close="session.expired = false">
      <p class="mt-1 text-[0.9375rem] text-muted">Bitte melde dich erneut an. Bereits gespeicherte Änderungen bleiben erhalten.</p>
      <button class="btn btn-primary btn-block mt-5" @click="login()">Erneut anmelden</button>
    </Sheet>
  </div>
</template>
