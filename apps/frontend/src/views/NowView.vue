<script setup lang="ts">
// Tab „Jetzt“: Läuft heute eine Reise, geht es direkt in ihren Heute-Modus. Sonst stehen hier die nächste Reise und
// alles, was bis dahin zu bezahlen ist oder ansteht, über alle Reisen nach Monat (lib/agenda.ts).
import { computed, onMounted, ref, watch } from 'vue';
import { RouterLink, useRouter } from 'vue-router';
import { api, type BudgetDto, type DeadlineOverviewDto, type RouteDto } from '../api/client';
import { useMeStore } from '../stores/me';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { agenda, belongs, type AgendaItem } from '../lib/agenda';
import { sectionLink } from '../lib/deadlines';
import { displayCurrency, ensureRate } from '../lib/displayCurrency';
import { countdownLabel, formatNearDate, parseIsoDate, todayIso } from '../lib/format';
import { activeTrip, nextTrip } from '../lib/nowTrip';
import { payWithUndo } from '../lib/payments';
import { deleteEpoch } from '../lib/undoDelete';
import RouteLoader from '../components/RouteLoader.vue';
import RowChevron from '../components/RowChevron.vue';
import PageHead from '../components/PageHead.vue';

const router = useRouter();
const trips = useTripsStore();
const me = useMeStore();
const today = todayIso();
const active = computed(() => activeTrip(trips.trips, today));
const next = computed(() => nextTrip(trips.trips, today));

const overview = ref<DeadlineOverviewDto | null>(null);
const budgets = ref(new Map<string, BudgetDto>());
const routes = ref(new Map<string, RouteDto[]>());
const loadError = ref<string | null>(null);
const groups = computed(() => (overview.value ? agenda(overview.value, trips.trips, budgets.value, routes.value) : []));

/** Lädt je Reise `fetch`, wo eine passende Frist offen ist; was fehlt, lässt nur Einzelheiten weg. */
async function loadFor<T>(data: DeadlineOverviewDto, kind: string, fetch: (tripId: string) => Promise<T>): Promise<Map<string, T>> {
  const ids = data.trips
    .filter((g) => g.deadlines.some((d) => d.kind === kind && belongs(d, trips.trips.find((t) => t.id === g.tripId))))
    .map((g) => g.tripId);
  const loaded = await Promise.all(ids.map((id) => fetch(id).then((value) => [id, value] as const).catch(() => null)));
  return new Map(loaded.filter((x) => x !== null));
}
async function load() {
  try {
    const data = await api.listAllDeadlines();
    [budgets.value, routes.value] = await Promise.all([
      loadFor(data, 'BUDGET_PAYMENT', api.getBudget), loadFor(data, 'ROUTE_BOARDING', api.listRoutes),
    ]);
    overview.value = data;
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(async () => {
  if (!trips.trips.length) await trips.load();
  if (active.value) {
    void router.replace({ name: 'trip-today', params: { id: active.value.id } });
    return;
  }
  await load();
});
useReloadOnSync(load);
watch(deleteEpoch, load); // nach „bezahlt“ und nach „Rückgängig“
watch([() => trips.trips.map((t) => t.currency), displayCurrency], ([list]) => { for (const c of new Set(list)) void ensureRate(c); }, { immediate: true });

const pay = useAction();
const markPaid = (item: AgendaItem) => pay.run(async () => {
  if (item.paymentId && !await payWithUndo(item.tripId, item.paymentId, me.me?.userId ?? '')) await load();
});

const format = (iso: string, options: Intl.DateTimeFormatOptions) => parseIsoDate(iso).toLocaleDateString('de-DE', options);
</script>

<template>
  <section>
    <PageHead title="Jetzt" />

    <RouterLink v-if="next" :to="{ name: 'trip', params: { id: next.id } }" class="card row mt-2 active:bg-fill">
      <span class="min-w-0 flex-1">
        <span class="line-clamp-3 break-words font-semibold">{{ next.title }}</span>
        <span class="row-sub num block">{{ countdownLabel(next.startDate, next.endDate) }}, ab {{ formatNearDate(next.startDate!, today) }}</span>
      </span>
      <RowChevron />
    </RouterLink>
    <p v-else-if="!trips.loading" class="row-sub mt-6 px-1 text-[0.9375rem]">Noch keine Reise geplant.</p>

    <p v-if="loadError" class="error-text mt-4">{{ loadError }}</p>
    <RouteLoader v-else-if="!overview" class="mt-8" />
    <p v-else-if="next && !groups.length" class="row-sub mt-6 px-1 text-[0.9375rem]">Bis zur Reise steht nichts an.</p>

    <p v-if="pay.error.value" role="alert" class="error-text">{{ pay.error.value }}</p>
    <template v-for="g in groups" :key="g.key">
      <h2 class="section-label" :class="{ '!text-danger': g.key === 'late' }">{{ g.label }}</h2>
      <ul class="group">
        <li v-for="x in g.items" :key="x.key" class="flex items-center">
          <RouterLink :to="sectionLink(x.section, x.tripId)" class="row min-w-0 flex-1 active:bg-fill">
            <span class="sr-only">{{ format(x.date, { weekday: 'long', day: 'numeric', month: 'long' }) }}:</span>
            <span class="num w-9 shrink-0 text-center leading-tight" aria-hidden="true">
              <span class="block text-[1.25rem] font-bold" :class="{ 'text-danger': x.late }">{{ format(x.date, { day: 'numeric' }) }}</span>
              <span class="row-sub block text-[0.75rem]">{{ format(x.date, x.late ? { month: 'short' } : { weekday: 'short' }) }}</span>
            </span>
            <span class="min-w-0 flex-1">
              <span class="block break-words">{{ x.title }}</span>
              <span class="row-sub num block break-words">{{ x.sub }}</span>
            </span>
            <RowChevron v-if="!x.paymentId" />
          </RouterLink>
          <button v-if="x.paymentId" type="button" class="btn-plain mr-2 shrink-0 font-semibold" :disabled="pay.pending.value" @click="markPaid(x)">
            Bezahlt<span class="sr-only">: {{ x.title }}</span>
          </button>
        </li>
      </ul>
    </template>
  </section>
</template>
