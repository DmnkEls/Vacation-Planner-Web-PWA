<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch, watchEffect } from 'vue';
import { RouterView, useRoute } from 'vue-router';
import { useAuthStore } from './stores/auth';
import { login } from './auth/keycloak';
import { useSessionStore } from './stores/session';
import { useTripDetailStore } from './stores/tripDetail';
import Sheet from './components/Sheet.vue';
import InfoTip from './components/InfoTip.vue';
import TabBar from './components/TabBar.vue';
import SideBar from './components/SideBar.vue';
import UndoToast from './components/UndoToast.vue';
import { networkOnline, offline } from './api/client';
import { useSignOut } from './composables/useSignOut';
import { usePushHealth } from './composables/usePushHealth';
import { useFitsScreen } from './lib/useFitsScreen';
import { tabFor } from './lib/tabs';
import { pageTitle } from './lib/pageTitle';

const auth = useAuthStore();
useFitsScreen();
const session = useSessionStore();
const showFailed = ref(false);
// „Abmelden“ steht unter „Mehr“ (#84); die Rückfrage bei ungesendeten Änderungen (#75) zeigt App.vue
const { confirming: confirmSignOut, signOutNow } = useSignOut();
const route = useRoute();
const showTabs = computed(() => auth.isAuthenticated && tabFor(route.path) !== null);
const detail = useTripDetailStore();
watchEffect(() => {
  document.title = pageTitle(route, detail.trip?.id === route.params.id ? detail.trip?.title : null);
});

// Push-Anmeldung dieses Geräts beim Öffnen und beim Zurückkehren prüfen; eine verlorene erneuert sich still.
const push = usePushHealth();
const checkPush = () => {
  if (document.visibilityState === 'visible' && auth.isAuthenticated && !auth.offlineMode) void push.check(auth.username);
};
watch(() => [auth.isAuthenticated, auth.offlineMode, auth.username], checkPush, { immediate: true });
onMounted(() => document.addEventListener('visibilitychange', checkPush));
onBeforeUnmount(() => document.removeEventListener('visibilitychange', checkPush));

const pendingText = (n: number) => `${n} Änderung${n === 1 ? '' : 'en'}`;
</script>

<template>
  <div class="min-h-dvh">
    <!-- Name der App nur auf Anmeldung und Einladung. Auf allen anderen Seiten zählt der Platz (am Computer steht er in der Seitenleiste) -->
    <header v-if="!showTabs" class="bar sticky top-0 z-10">
      <div class="mx-auto flex h-14 max-w-2xl items-center justify-between px-4">
        <div class="flex items-center gap-2">
          <img src="/favicon.svg" width="28" height="28" alt="" class="rounded-[7px] shadow-sm" />
          <span class="text-[1.0625rem] font-semibold tracking-tight">Vacation Planner</span>
        </div>
      </div>
    </header>

    <!-- Offline-/Sync-Status -->
    <!-- Ab 1024 px: Seitenleiste statt Tab-Leiste (#90) -->
    <SideBar v-if="showTabs" class="hidden lg:flex" />

    <div v-if="!offline.online.value || offline.pending.value.length || offline.failed.value.length" class="mx-auto max-w-2xl px-4 pt-3" :class="{ 'lg:ml-[260px] lg:mr-0 lg:max-w-none lg:px-10': showTabs }">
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

    <!-- Unten nur so viel Platz wie die Tab-Leiste braucht (49 px + Safe Area) und ein kleiner Abstand – mehr Leerraum
         macht Seiten scrollbar, deren Inhalt eigentlich auf den Bildschirm passt. -->
    <main
      class="mx-auto max-w-2xl px-4"
      :class="showTabs
        ? ['pt-2 lg:pt-6 pb-[calc(49px+0.5rem+var(--safe-bottom))] lg:pb-12',
           route.meta.wide ? 'lg:ml-[260px] lg:mr-0 lg:max-w-none lg:px-8' : 'lg:ml-[calc(260px+max(0px,(100vw-260px-42rem)/2))] lg:mr-auto']
        : 'pt-6 pb-[calc(1.5rem+var(--safe-bottom))]'"
    >
      <RouterView />
    </main>

    <TabBar v-if="showTabs" class="lg:hidden" />
    <UndoToast />

    <Sheet v-if="showFailed" title="Nicht übernommen" view @close="showFailed = false">
      <p class="mt-1 text-[0.9375rem] text-muted">Diese Änderungen hat der Server abgelehnt, zum Beispiel weil sich Rechte geändert haben oder die Reise gelöscht wurde.</p>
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

    <Sheet v-if="session.expired" title="Sitzung abgelaufen" view @close="session.expired = false">
      <p class="mt-1 text-[0.9375rem] text-muted">Bitte melde dich erneut an. Bereits gespeicherte Änderungen bleiben erhalten.</p>
      <button class="btn btn-primary btn-block mt-5" @click="login()">Erneut anmelden</button>
    </Sheet>
  </div>
</template>
