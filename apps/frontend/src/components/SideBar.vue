<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { useTripsStore } from '../stores/trips';
import { useMeStore } from '../stores/me';
import { useSignOut } from '../composables/useSignOut';
import { tabFor } from '../lib/tabs';
import { STATUS_LABELS } from '../lib/tripStatus';

// Seitenleiste ab 1024 px (iPad-/Mac-Muster, #90): Bereiche, Reisen, Profil. Ersetzt dort die Tab-Leiste.
const route = useRoute();
const trips = useTripsStore();
const me = useMeStore();
const { signOut, signingOut } = useSignOut();
onMounted(() => { if (!trips.trips.length && !trips.loading) void trips.load(); });

const tab = computed(() => tabFor(route.path));
const tripId = computed(() => (route.path.startsWith('/trips/') ? String(route.params.id ?? '') : ''));
const items = computed(() => [
  { to: '/', label: 'Reisen', active: tab.value === 'trips' && !tripId.value },
  { to: '/calendar', label: 'Kalender', active: tab.value === 'calendar' },
  { to: '/deadlines', label: 'Fristen', active: tab.value === 'deadlines' },
  { to: '/leave', label: 'Urlaubstage', active: route.path === '/leave' },
  { to: '/packing-templates', label: 'Packlisten-Vorlagen', active: route.path === '/packing-templates' },
]);
const visibleTrips = computed(() => trips.trips.filter((t) => t.status !== 'ARCHIVED'));
</script>

<template>
  <aside class="side-bar fixed bottom-0 left-0 top-14 z-10 flex w-[260px] flex-col overflow-y-auto px-3 py-4" aria-label="Seitenleiste">
    <nav aria-label="Hauptnavigation">
      <ul class="space-y-0.5">
        <li v-for="i in items" :key="i.to">
          <RouterLink :to="i.to" class="side-item" :class="{ active: i.active }" :aria-current="i.active ? 'page' : undefined">{{ i.label }}</RouterLink>
        </li>
      </ul>
    </nav>

    <template v-if="visibleTrips.length">
      <p class="section-label mb-1 mt-6 px-3">Reisen</p>
      <ul class="space-y-0.5">
        <li v-for="t in visibleTrips" :key="t.id">
          <RouterLink
            :to="{ name: 'trip', params: { id: t.id } }"
            class="side-item"
            :class="{ active: tripId === t.id }"
            :aria-current="tripId === t.id ? 'page' : undefined"
          >
            <span class="min-w-0 flex-1 truncate">{{ t.title }}</span>
            <span class="shrink-0 text-[0.75rem]" :class="tripId === t.id ? 'text-white/80' : 'text-muted'">{{ STATUS_LABELS[t.status] }}</span>
          </RouterLink>
        </li>
      </ul>
    </template>

    <div class="mt-auto border-t border-line pt-3">
      <p class="truncate px-3 text-[0.875rem] font-medium">{{ me.me?.displayName ?? 'Angemeldet' }}</p>
      <button class="side-item w-full !text-danger" :disabled="signingOut" @click="signOut">Abmelden</button>
    </div>
  </aside>
</template>
