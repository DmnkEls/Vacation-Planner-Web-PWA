<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { useTripsStore } from '../stores/trips';
import { useMeStore } from '../stores/me';
import { useSignOut } from '../composables/useSignOut';
import { tabFor } from '../lib/tabs';
import { STATUS_LABELS } from '../lib/tripStatus';

// Seitenleiste ab 1024 px (iPad-/Mac-Muster, #90): Bereiche, Reisen, Verwalten, Profil. Ersetzt dort die Tab-Leiste,
// deshalb muss jeder Tab auch hier stehen.
const route = useRoute();
const trips = useTripsStore();
const me = useMeStore();
const { signOut, signingOut } = useSignOut();
onMounted(() => { if (!trips.trips.length && !trips.loading) void trips.load(); });

const tab = computed(() => tabFor(route.path));
const tripId = computed(() => (route.path.startsWith('/trips/') ? String(route.params.id ?? '') : ''));
const items = computed(() => [
  { to: '/', label: 'Reisen', active: tab.value === 'trips', parent: !!tripId.value },
  { to: '/jetzt', label: 'Jetzt', active: route.path === '/jetzt' },
  { to: '/calendar', label: 'Kalender', active: tab.value === 'calendar' },
  { to: '/deadlines', label: 'Fristen', active: route.path === '/deadlines' },
  { to: '/welt', label: 'Welt', active: tab.value === 'world' },
]);
const manage = computed(() => {
  const own = [
    { to: '/import', label: 'Buchung importieren', active: route.path === '/import' || route.path.startsWith('/import/') },
    { to: '/leave', label: 'Urlaubstage', active: route.path === '/leave' },
    { to: '/packing-templates', label: 'Packlisten-Vorlagen', active: route.path === '/packing-templates' },
  ];
  // „Mehr“ steht für alles, was hier keinen eigenen Eintrag hat: Benachrichtigungen, Erinnerungen, Adresse, Währung
  const more = tab.value === 'more' && route.path !== '/deadlines' && !own.some((i) => i.active);
  return [...own, { to: '/more', label: 'Mehr', active: more }];
});
const visibleTrips = computed(() => trips.trips.filter((t) => t.status !== 'ARCHIVED'));
/** Die offene Reise in der scrollenden Liste zeigen. */
const list = ref<HTMLElement | null>(null);
watch([tripId, () => visibleTrips.value.length], () => void nextTick(() => {
  list.value?.querySelector('[aria-current="page"]')?.scrollIntoView?.({ block: 'nearest' });
}), { immediate: true });
</script>

<template>
  <aside class="side-bar fixed inset-y-0 left-0 z-10 flex w-[260px] flex-col overflow-y-auto px-3 py-4" aria-label="Seitenleiste">
    <div class="mb-4 flex shrink-0 items-center gap-2 px-3">
      <img src="/favicon.svg" width="28" height="28" alt="" class="rounded-[7px] shadow-sm" />
      <span class="text-[1.0625rem] font-semibold tracking-tight">Vacation Planner</span>
    </div>
    <nav class="shrink-0" aria-label="Hauptnavigation">
      <ul class="space-y-0.5">
        <li v-for="i in items" :key="i.to">
          <!-- In einer Reise ist „Reisen“ der Bereich, die Seite selbst steht unter „Meine Reisen“ -->
          <RouterLink :to="i.to" class="side-item" :class="{ active: i.active }" :aria-current="i.active ? (i.parent ? 'true' : 'page') : undefined">{{ i.label }}</RouterLink>
        </li>
      </ul>
    </nav>

    <!-- Viele Reisen scrollen in ihrem eigenen Bereich, damit „Verwalten“ und das Profil sichtbar bleiben -->
    <div v-if="visibleTrips.length" ref="list" class="overflow-y-auto" :class="visibleTrips.length > 2 ? 'min-h-[10rem]' : 'shrink-0'">
      <p class="section-label mb-1 mt-6 px-3">Meine Reisen</p>
      <ul class="space-y-0.5">
        <li v-for="t in visibleTrips" :key="t.id">
          <RouterLink
            :to="{ name: 'trip', params: { id: t.id } }"
            class="side-item"
            :class="{ current: tripId === t.id }"
            :aria-current="tripId === t.id ? 'page' : undefined"
          >
            <span class="min-w-0 flex-1 truncate">{{ t.title }}</span>
            <span class="shrink-0 text-[0.75rem] text-muted">{{ STATUS_LABELS[t.status] }}</span>
          </RouterLink>
        </li>
      </ul>
    </div>

    <nav class="mb-4 shrink-0" aria-label="Verwalten">
      <p class="section-label mb-1 mt-6 px-3">Verwalten</p>
      <ul class="space-y-0.5">
        <li v-for="i in manage" :key="i.to">
          <RouterLink :to="i.to" class="side-item" :class="{ active: i.active }" :aria-current="i.active ? 'page' : undefined">{{ i.label }}</RouterLink>
        </li>
      </ul>
    </nav>

    <div class="mt-auto shrink-0 border-t border-line pt-3">
      <p class="truncate px-3 text-[0.875rem] font-medium">{{ me.me?.displayName ?? 'Angemeldet' }}</p>
      <button class="side-item w-full !text-danger" :disabled="signingOut" @click="signOut">Abmelden</button>
    </div>
  </aside>
</template>
