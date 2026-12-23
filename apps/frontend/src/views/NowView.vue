<script setup lang="ts">
// Tab „Jetzt“: Läuft heute eine Reise, geht es direkt in den Heute-Modus dieser Reise. Sonst zeigt der Tab
// die nächste Reise mit Countdown und Abkürzungen zu Fristen und Packliste.
import { computed, onMounted } from 'vue';
import { useRouter, RouterLink } from 'vue-router';
import { useTripsStore } from '../stores/trips';
import { countdownLabel, todayIso } from '../lib/format';
import { activeTrip, nextTrip } from '../lib/nowTrip';

const router = useRouter();
const trips = useTripsStore();
const today = todayIso();
const active = computed(() => activeTrip(trips.trips, today));
const next = computed(() => nextTrip(trips.trips, today));

onMounted(async () => {
  if (!trips.trips.length) await trips.load();
  if (active.value) router.replace({ name: 'trip-today', params: { id: active.value.id } });
});
</script>

<template>
  <div class="mx-auto max-w-[480px] pb-8">
    <h1 class="large-title mt-1 px-1">Jetzt</h1>

    <section v-if="next" class="card mt-5 p-5" aria-label="Nächste Reise">
      <p class="row-sub uppercase tracking-wide">Nächste Reise</p>
      <p class="mt-1 text-[1.25rem] font-semibold">{{ next.title }}</p>
      <p v-if="next.destination" class="row-sub">{{ next.destination }}</p>
      <p v-if="countdownLabel(next.startDate, next.endDate)" class="mt-3 text-[1.75rem] font-bold text-accent">
        {{ countdownLabel(next.startDate, next.endDate) }}
      </p>
      <p class="row-sub mt-2">Am ersten Reisetag öffnet sich dieser Tab mit dem Tagesplan.</p>
    </section>
    <p v-else class="row-sub mt-6 px-1">Noch keine Reise geplant.</p>

    <nav v-if="next" class="group mt-4" aria-label="Abkürzungen zur nächsten Reise">
      <RouterLink :to="{ name: 'trip-deadlines', params: { id: next.id } }" class="row">Offene Fristen</RouterLink>
      <RouterLink :to="{ name: 'trip-packing', params: { id: next.id } }" class="row">Packliste</RouterLink>
    </nav>
  </div>
</template>
