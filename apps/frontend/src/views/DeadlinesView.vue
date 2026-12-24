<script setup lang="ts">
// Fristen über alle Reisen (#22), nach Datum: „Zahlungen“ sind zu erledigen, „Termine“ (Flüge, Check-ins, Stornofristen)
// gehen von selbst vorbei. Am Handy zwei Reiter, am Computer zwei Spalten.
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type DeadlineOverviewDto } from '../api/client';
import { useTripsStore } from '../stores/trips';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { deleteEpoch } from '../lib/undoDelete';
import { byDueDate, groupDeadlines, isPayment } from '../lib/deadlines';
import DeadlineList, { type DeadlineRow } from '../components/DeadlineList.vue';
import InfoTip from '../components/InfoTip.vue';
import PageHead from '../components/PageHead.vue';
import RouteLoader from '../components/RouteLoader.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';

type Tab = 'zahlungen' | 'termine';

const route = useRoute();
const router = useRouter();
const store = useTripsStore();
const wide = useWide();
const data = ref<DeadlineOverviewDto | null>(null);
const loadError = ref<string | null>(null);
/** Reiter beim Öffnen: „Termine“, wenn nichts zu bezahlen ist. Nach dem letzten „Bezahlt“ springt er nicht um. */
const start = ref<Tab>('zahlungen');

const rows = computed<DeadlineRow[]>(() => (data.value?.trips ?? []).flatMap((g) => {
  const trip = store.trips.find((t) => t.id === g.tripId);
  return groupDeadlines(g.deadlines).open.map((deadline) => ({
    deadline, currency: trip?.currency ?? 'EUR', editable: g.editable, tripTitle: trip?.title ?? 'Reise',
  }));
}).sort((a, b) => byDueDate(a.deadline, b.deadline)));

const lists = computed(() => {
  const payments = rows.value.filter((r) => isPayment(r.deadline));
  const events = rows.value.filter((r) => !isPayment(r.deadline));
  return [
    { id: 'zahlungen' as Tab, name: 'Zahlungen', rows: payments, empty: 'Nichts zu bezahlen', hint: 'Zahlungen kommen aus den Kosten deiner Reisen.' },
    { id: 'termine' as Tab, name: 'Termine', rows: events, empty: 'Keine Termine', hint: 'Flüge, Check-ins und Stornofristen kommen aus deinen Reisen.' },
  ];
});
const tabs = computed(() => lists.value.map((l) => ({ id: l.id, label: l.rows.length ? `${l.name} ${l.rows.length}` : l.name })));
/** Der gewählte Reiter steht in der Adresse, damit „Zurück“ aus einer Reise wieder dort landet. */
const tab = computed<Tab>({
  get: () => lists.value.find((l) => l.id === route.query.ansicht)?.id ?? start.value,
  set: (ansicht) => void router.replace({ query: { ...route.query, ansicht } }),
});
const shown = computed(() => lists.value.filter((l) => wide.value || l.id === tab.value));

async function load() {
  try {
    const [overview] = await Promise.all([api.listAllDeadlines(), store.trips.length ? undefined : store.load()]);
    const first = !data.value;
    data.value = overview;
    if (first && rows.value.length && !lists.value[0].rows.length) start.value = 'termine';
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);
watch(deleteEpoch, load); // nach „Bezahlt“ und nach „Rückgängig“
</script>

<template>
  <section>
    <PageHead title="Fristen" more="phone"><InfoTip term="deadlines" /></PageHead>

    <p v-if="loadError" class="error-text">{{ loadError }}</p>
    <RouteLoader v-else-if="!data" class="mt-8" />

    <div v-else-if="!rows.length" class="mt-16 px-6 text-center">
      <p class="text-[1.0625rem] font-semibold">{{ data.trips.length ? 'Keine offenen Fristen' : 'Noch keine Fristen' }}</p>
      <p class="row-sub mt-1">Sie entstehen von selbst, wenn du Zahlungen, eine Unterkunft oder einen Flug einträgst.</p>
    </div>

    <template v-else>
      <SegmentedTabs v-if="!wide" v-model="tab" class="mt-2" :tabs="tabs" label="Ansicht" prefix="deadlines" />
      <div class="lg:grid lg:grid-cols-2 lg:items-start lg:gap-x-6">
        <div
          v-for="l in shown" :id="wide ? undefined : 'deadlines-panel'" :key="l.id" class="max-lg:mt-3"
          :role="wide ? undefined : 'tabpanel'" :aria-labelledby="wide ? undefined : `deadlines-tab-${l.id}`"
        >
          <h2 v-if="wide" class="section-label">{{ l.name }}</h2>
          <DeadlineList v-if="l.rows.length" :rows="l.rows" :today="data.today" @changed="load" />
          <div v-else class="px-6 text-center max-lg:mt-16" :class="{ 'card py-8': wide }">
            <p class="text-[1.0625rem] font-semibold">{{ l.empty }}</p>
            <p class="row-sub mt-1">{{ l.hint }}</p>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>
