<script setup lang="ts">
import { prefetchPackingSuggestions } from '../lib/packingPrefetch';
import RouteLoader from '../components/RouteLoader.vue';
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange } from '../lib/format';
import { STATUS_LABELS, STATUS_ORDER, statusChipClass } from '../lib/tripStatus';
import type { TripStatus } from '../api/client';
import Sheet from '../components/Sheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import type { Place } from '../lib/weather';

const store = useTripsStore();
const router = useRouter();
const creating = ref(false);
const { pending, error, run } = useAction();
const form = reactive({ title: '', destination: '', startDate: '', endDate: '', latitude: null as number | null, longitude: null as number | null });
function pick(p: Place | null) {
  form.latitude = p?.latitude ?? null;
  form.longitude = p?.longitude ?? null;
}

onMounted(() => store.load());
useReloadOnSync(() => store.load());

// Kommende Reisen zuerst (nach Startdatum), Reisen ohne Datum am Ende.
const sorted = computed(() =>
  [...store.trips].sort((a, b) => (a.startDate ?? '9999').localeCompare(b.startDate ?? '9999')),
);

// Filter nach Status (#15): „Alle“ plus jeder Status, der in der Liste vorkommt.
const filter = ref<TripStatus | 'ALL'>('ALL');
const availableStatuses = computed(() => STATUS_ORDER.filter((s) => store.trips.some((t) => t.status === s)));
const visible = computed(() => {
  const f = filter.value;
  return f === 'ALL' ? sorted.value : sorted.value.filter((t) => t.status === f);
});

function open() {
  Object.assign(form, { title: '', destination: '', startDate: '', endDate: '', latitude: null, longitude: null });
  error.value = null;
  creating.value = true;
}

async function createTrip() {
  const trip = await run(() =>
    store.create({
      title: form.title.trim(),
      destination: form.destination.trim() || undefined,
      latitude: form.latitude,
      longitude: form.longitude,
      startDate: form.startDate || undefined,
      endDate: form.endDate || undefined,
      currency: 'EUR',
    }),
  );
  if (trip) {
    creating.value = false;
    void prefetchPackingSuggestions(trip); // Packvorschläge im Hintergrund vorbereiten (#151)
    router.push({ name: 'trip', params: { id: trip.id } });
  }
}
</script>

<template>
  <section>
    <div class="flex items-end justify-between px-1">
      <h1 class="large-title">Reisen</h1>
      <button class="btn btn-tinted hit-44 mb-1 !min-h-[36px] !px-4 !text-[0.9375rem]" aria-label="Neue Reise" @click="open">+ Neu</button>
    </div>

    <!-- Filter nach Status -->
    <div
      v-if="availableStatuses.length > 1"
      class="-mx-4 mt-4 flex gap-2 overflow-x-auto px-4 [scrollbar-width:none]"
      role="group"
      aria-label="Nach Status filtern"
    >
      <button class="chip-btn" :class="{ active: filter === 'ALL' }" :aria-pressed="filter === 'ALL'" @click="filter = 'ALL'">Alle</button>
      <button
        v-for="s in availableStatuses"
        :key="s"
        class="chip-btn shrink-0"
        :class="{ active: filter === s }"
        :aria-pressed="filter === s"
        @click="filter = s"
      >{{ STATUS_LABELS[s] }}</button>
    </div>

    <RouteLoader v-if="store.loading && !store.trips.length" class="mt-8" />
    <p v-else-if="store.error" class="error-text">{{ store.error }}</p>

    <div v-else-if="store.trips.length === 0" class="mt-12 px-6 text-center">
      <p class="text-[1.375rem] font-semibold">Noch keine Reisen</p>
      <p class="row-sub mx-auto mt-1 max-w-xs text-[0.9375rem]">Plane deinen ersten Urlaub. Danach kommen Sparplan, Mitreisende und Kosten dazu.</p>
      <button class="btn btn-primary mt-6" @click="open">Erste Reise anlegen</button>
    </div>

    <p v-else-if="visible.length === 0" class="row-sub mt-10 text-center">Keine Reisen mit diesem Status.</p>

    <ul v-else class="group mt-5">
      <li v-for="t in visible" :key="t.id">
        <button class="row w-full text-left active:bg-fill" @click="router.push({ name: 'trip', params: { id: t.id } })">
          <div class="min-w-0 flex-1">
            <p class="truncate font-medium">{{ t.title }}</p>
            <p class="row-sub">
              <span v-if="t.destination">{{ t.destination }} · </span><span class="num">{{ formatRange(t.startDate, t.endDate) }}</span>
            </p>
          </div>
          <div class="flex shrink-0 flex-col items-end gap-1">
            <span class="chip" :class="statusChipClass(t.status)">{{ STATUS_LABELS[t.status] ?? t.status }}</span>
            <span v-if="countdownLabel(t.startDate, t.endDate)" class="chip">{{ countdownLabel(t.startDate, t.endDate) }}</span>
          </div>
          <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
            <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </button>
      </li>
    </ul>

    <Sheet v-if="creating" title="Neue Reise" @close="creating = false">
      <form class="mt-2" @submit.prevent="createTrip">
        <div class="group">
          <input v-model="form.title" aria-label="Titel" placeholder="Titel, z. B. Portugal 2027" class="field" required />
          <PlaceSearch v-model="form.destination" :located="form.latitude !== null" @pick="pick" />
          <div class="row gap-3">
            <span class="shrink-0">Zeitraum</span>
            <div class="flex min-w-0 flex-1 items-center justify-end gap-2">
              <input v-model="form.startDate" type="date" aria-label="Von" class="num min-w-0 bg-transparent text-[1.0625rem] text-accent outline-none" />
              <span class="text-muted" aria-hidden="true">–</span>
              <input v-model="form.endDate" type="date" aria-label="Bis" :min="form.startDate" class="num min-w-0 bg-transparent text-[1.0625rem] text-accent outline-none" />
            </div>
          </div>
        </div>
        <p v-if="error" class="error-text !mx-0">{{ error }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="pending || !form.title.trim()">Anlegen</button>
      </form>
    </Sheet>
  </section>
</template>
