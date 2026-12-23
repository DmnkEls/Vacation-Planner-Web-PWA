<script setup lang="ts">
import DateRangeField from '../components/DateRangeField.vue';
import { prefetchPackingSuggestions } from '../lib/packingPrefetch';
import RouteLoader from '../components/RouteLoader.vue';
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRouter } from 'vue-router';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange, shortPlace, todayIso } from '../lib/format';
import { tripDays } from '../lib/activities';
import { loadFirstStep, type NextStep } from '../lib/nextSteps';
import { groupTrips } from '../lib/tripOrder';
import { STATUS_LABELS, statusChipClass } from '../lib/tripStatus';
import type { TripDto } from '../api/client';
import PlusIcon from '../components/PlusIcon.vue';
import RowChevron from '../components/RowChevron.vue';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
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
  // Ist noch kein Titel da, nimmt der Ort (z. B. „Lissabon“) als Vorschlag. Änderbar, bleibt nicht stehen, wenn man selbst getippt hat.
  if (p && !form.title.trim()) form.title = p.label.split(',')[0].trim();
}

onMounted(() => store.load());
useReloadOnSync(() => store.load());

// Gliederung statt Filter: die nächste feste Reise groß, dann Geplantes, Ideen und eingeklappt Vergangenes (lib/tripOrder)
const today = todayIso();
const groups = computed(() => groupTrips(store.trips, today));
const pastOpen = ref(false);
const listed = computed(() => [
  { label: 'Geplant', trips: groups.value.planned },
  { label: 'Ideen', trips: groups.value.ideas },
].filter((g) => g.trips.length));

/** Zweite Zeile: Zeitraum; bei Ideen, was möglich ist. */
function subLine(t: TripDto): string {
  if (t.status !== 'IDEA') return formatRange(t.startDate, t.endDate);
  const n = t.periods?.length ?? 0;
  if (n > 1) return `${n} mögliche Zeiträume`;
  if (!t.startDate) return 'Noch kein Zeitraum';
  return `${formatRange(t.startDate, t.endDate)}${(t.endDate ?? t.startDate) < today ? '' : ' möglich'}`;
}
/** „in 64 Tagen“, während der Reise „Tag 3 von 15“. */
const countdown = computed(() => {
  const t = groups.value.main;
  if (!t) return null;
  if (!groups.value.running) return countdownLabel(t.startDate, t.endDate);
  const days = tripDays(t.startDate, t.endDate);
  return `Tag ${days.indexOf(today) + 1} von ${days.length}`;
});

// Was bei der nächsten Reise als Erstes zu tun ist
const firstStep = ref<NextStep | null>(null);
async function loadStep() {
  const trip = groups.value.main;
  const step = trip ? await loadFirstStep(trip, today) : null;
  if (groups.value.main?.id === trip?.id) firstStep.value = step;
}
watch(() => groups.value.main?.id, () => { firstStep.value = null; void loadStep(); }, { immediate: true });
useReloadOnSync(loadStep);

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
    <div class="flex items-center justify-between px-1">
      <h1 class="large-title">Reisen</h1>
      <button class="btn-round" aria-label="Neue Reise" @click="open"><PlusIcon /></button>
    </div>

    <RouteLoader v-if="store.loading && !store.trips.length" class="mt-8" />
    <p v-else-if="store.error" class="error-text">{{ store.error }}</p>

    <div v-else-if="store.trips.length === 0" class="mt-12 px-6 text-center">
      <p class="text-[1.375rem] font-semibold">Noch keine Reisen</p>
      <p class="row-sub mx-auto mt-1 max-w-xs text-[0.9375rem]">Plane deinen ersten Urlaub. Danach kommen Sparplan, Mitreisende und Kosten dazu.</p>
      <button class="btn btn-primary mt-6" @click="open">Erste Reise anlegen</button>
    </div>

    <template v-else>
      <template v-if="groups.main">
        <h2 class="section-label">{{ groups.running ? 'Läuft gerade' : 'Nächste Reise' }}</h2>
        <RouterLink :to="{ name: 'trip', params: { id: groups.main.id } }" class="card block p-4 active:bg-fill">
          <span class="flex items-start justify-between gap-3">
            <span class="line-clamp-3 min-w-0 break-words text-[1.375rem] font-bold leading-snug">{{ groups.main.title }}</span>
            <span class="chip mt-1 shrink-0" :class="statusChipClass(groups.main.status)">{{ STATUS_LABELS[groups.main.status] }}</span>
          </span>
          <span class="row-sub num mt-0.5 block text-[0.9375rem]">{{ [shortPlace(groups.main.destination), subLine(groups.main)].filter(Boolean).join(' · ') }}</span>
          <span v-if="countdown" class="num mt-3 block text-[1.625rem] font-bold leading-tight text-accent">{{ countdown }}</span>
          <span v-if="firstStep" class="row-sub mt-1 block break-words text-[0.9375rem]">Als Nächstes: {{ firstStep.title }}</span>
        </RouterLink>
      </template>

      <template v-for="g in listed" :key="g.label">
        <h2 class="section-label">{{ g.label }}</h2>
        <ul class="group">
          <li v-for="t in g.trips" :key="t.id">
            <RouterLink :to="{ name: 'trip', params: { id: t.id } }" class="row active:bg-fill">
              <span class="min-w-0 flex-1">
                <span class="line-clamp-3 break-words">{{ t.title }}</span>
                <span class="row-sub num block">{{ subLine(t) }}</span>
              </span>
              <span v-if="t.status !== 'IDEA'" class="chip shrink-0" :class="statusChipClass(t.status)">{{ STATUS_LABELS[t.status] }}</span>
              <RowChevron />
            </RouterLink>
          </li>
        </ul>
      </template>

      <div v-if="groups.past.length" class="group mt-7">
        <button type="button" class="row w-full text-left active:bg-fill" :aria-expanded="pastOpen" aria-controls="past-trips" @click="pastOpen = !pastOpen">
          <span class="flex-1">Vergangene Reisen</span>
          <span class="num text-[0.9375rem] text-muted">{{ groups.past.length }}</span>
          <RowChevron class="transition-transform" :class="{ 'rotate-90': pastOpen }" />
        </button>
        <ul v-if="pastOpen" id="past-trips" class="divide-y-[0.5px] divide-line">
          <li v-for="t in groups.past" :key="t.id">
            <RouterLink :to="{ name: 'trip', params: { id: t.id } }" class="row active:bg-fill">
              <span class="min-w-0 flex-1">
                <span class="line-clamp-3 break-words">{{ t.title }}</span>
                <span class="row-sub num block">{{ subLine(t) }}</span>
              </span>
              <!-- Vorbei, aber noch nicht archiviert: der Status sagt, was fehlt -->
              <span v-if="t.status !== 'ARCHIVED'" class="chip shrink-0" :class="statusChipClass(t.status)">{{ STATUS_LABELS[t.status] }}</span>
              <RowChevron />
            </RouterLink>
          </li>
        </ul>
      </div>
    </template>

    <Sheet v-if="creating" form title="Neue Reise" @close="creating = false">
      <FormBody submit-label="Anlegen" :error="error" :pending="pending" :disabled="!form.title.trim()" @submit="createTrip">
        <FormField v-slot="{ attrs }" name="title" label="Titel">
          <input v-bind="attrs" v-model="form.title" placeholder="z. B. Portugal 2027" class="field" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="destination" label="Reiseziel" optional>
          <PlaceSearch v-bind="attrs" v-model="form.destination" placeholder="Stadt oder Region" :located="form.latitude !== null" @pick="pick" />
        </FormField>
        <FormField v-slot="{ attrs }" name="period" label="Zeitraum" optional>
          <DateRangeField v-bind="attrs" v-model:start="form.startDate" v-model:end="form.endDate" title="Zeitraum" variant="field" clearable />
        </FormField>
      </FormBody>
    </Sheet>
  </section>
</template>
