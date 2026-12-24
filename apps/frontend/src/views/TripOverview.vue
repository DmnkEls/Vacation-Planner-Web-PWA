<script setup lang="ts">
// Übersicht einer Reise: was als Nächstes ansteht, darunter die Bereiche als Kacheln mit ihrem Stand. Wetter und Sparplan
// öffnen ein Fenster, den nächsten Flug nennt „Strecken“: So passt die Seite am Handy auf einen Bildschirm.
// Am Computer stehen die Bereiche als Reiter im Kopf (TripLayout). Dafür zeigt die Seite Flüge, Karte und Kosten.
import { computed, defineAsyncComponent, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import {
  api, cachedGet, type AccommodationOptionDto, type ActivityDto, type BudgetDto, type DeadlineDto, type DeadlinesDto, type PackingItemDto,
  type RouteDto, type SavingsPlanDto, type TripLeaveCostDto,
} from '../api/client';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useBookingImports } from '../lib/useBookingImports';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, todayIso } from '../lib/format';
import { displayCurrency, ensureRate } from '../lib/displayCurrency';
import { nextSteps } from '../lib/nextSteps';
import { payWithUndo } from '../lib/payments';
import { listPlaceLabel, wallClock } from '../lib/routes';
import { paidPercent } from '../lib/costView';
import { roundMoney, sectionStatus, sectionTitle, TRIP_SECTIONS, type TripSectionName } from '../lib/tripSections';
import { deleteEpoch } from '../lib/undoDelete';
import { useWide } from '../lib/useWide';
import NextSteps from '../components/NextSteps.vue';
import RouteLoader from '../components/RouteLoader.vue';
import RowChevron from '../components/RowChevron.vue';
import SavingsPlan from '../components/SavingsPlan.vue';
import Sheet from '../components/Sheet.vue';
import TripAddSheet from '../components/TripAddSheet.vue';
import TripPeriods from '../components/TripPeriods.vue';
import WeatherCard from '../components/WeatherCard.vue';

/** „+“ im Kopf der Reise (TripLayout). */
const adding = defineModel<boolean>('adding', { default: false });

const TripMapCard = defineAsyncComponent(() => import('../components/TripMapCard.vue'));
const wide = useWide();
const route = useRoute();
const detail = useTripDetailStore();
const meStore = useMeStore();
const tripId = String(route.params.id);
const today = todayIso();
const currency = computed(() => detail.trip?.currency ?? 'EUR');
// Anzeigewährung (#110): Kurs für den Sparplan bereithalten
watch([currency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });

const loadError = ref<string | null>(null);
const budget = ref<BudgetDto | null>(null);
const stays = ref<AccommodationOptionDto[]>([]);
const routes = ref<RouteDto[]>([]);
const activities = ref<ActivityDto[]>([]);
const deadlines = ref<DeadlineDto[]>([]);
const packing = ref<PackingItemDto[]>([]);
const plan = ref<SavingsPlanDto | null>(null);
const leaveCost = ref<TripLeaveCostDto | null>(null);

/** Urlaubstage der Zeiträume; ohne sie bleibt die Seite nutzbar. */
async function loadLeaveCost() {
  if (['IDEA', 'RESERVED'].includes(detail.trip?.status ?? '')) leaveCost.value = await api.tripLeaveCost(tripId).catch(() => null);
}

async function loadMoney() {
  const [b, d] = await Promise.all([api.getBudget(tripId), api.listDeadlines(tripId).catch(() => null)]);
  budget.value = b;
  if (d) deadlines.value = d.deadlines;
}
/** Kosten und Sparplan gehören zur Seite; fehlt eine der übrigen Abfragen, bleibt nur ihr Stand leer. */
async function load() {
  const extras = [
    api.listAccommodation(tripId).then((x) => { stays.value = x; }),
    api.listRoutes(tripId).then((x) => { routes.value = x; }),
    api.listActivities(tripId).then((x) => { activities.value = x; }),
    api.listPacking(tripId).then((x) => { packing.value = x; }),
    loadLeaveCost(),
  ];
  try {
    const [savings] = await Promise.all([api.getSavings(tripId), loadMoney()]);
    plan.value = savings ?? null;
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
  await Promise.allSettled(extras);
}
/** Füllt die Seite mit dem letzten bekannten Stand; falsch, wenn davon etwas fehlt (Reise auf diesem Gerät noch nie geöffnet). */
function showCached(): boolean {
  const known = <T>(path: string) => cachedGet<T>(`/api/v1/trips/${tripId}/${path}`);
  const c = {
    budget: known<BudgetDto>('budget'), deadlines: known<DeadlinesDto>('deadlines'), stays: known<AccommodationOptionDto[]>('accommodation-options'),
    routes: known<RouteDto[]>('routes'), activities: known<ActivityDto[]>('activities'), packing: known<PackingItemDto[]>('packing'),
  };
  if (!c.budget || !c.stays || !c.routes || !c.activities || !c.packing || !imports.showCached()) return false;
  // Was schon frisch da ist, steht auch im Speicher: Überschreiben schadet nicht
  budget.value = c.budget;
  deadlines.value = c.deadlines?.deadlines ?? [];
  stays.value = c.stays;
  routes.value = c.routes;
  activities.value = c.activities;
  packing.value = c.packing;
  plan.value = known<SavingsPlanDto>('savings-plan') ?? null;
  leaveCost.value = cachedGet<TripLeaveCostDto>(`/api/v1/leave/trips/${tripId}`) ?? null;
  return true;
}
useReloadOnSync(load);
watch(deleteEpoch, () => { void loadMoney().catch(() => undefined); }); // nach „bezahlt“ und nach „Rückgängig“

/** Archivierte Reisen sind schreibgeschützt (#15). */
const canEdit = computed(() => detail.canEdit && detail.trip?.status !== 'ARCHIVED');
const imports = reactive(useBookingImports({ tripId, upload: () => canEdit.value, onImported: load }));
const steps = computed(() => (detail.trip ? nextSteps({
  trip: detail.trip, today, budget: budget.value, stays: stays.value, checking: imports.checking, reviews: imports.reviews,
}) : []));

// Was einmal zu sehen ist, bleibt an seinem Platz, sonst trifft ein Tipp daneben. Deshalb erscheint alles zusammen:
// sofort, wenn die Antworten schnell da sind, sonst mit dem letzten bekannten Stand. Gibt es keinen, wartet die Seite kurz.
const CACHE_AFTER = 400;
const GIVE_UP_AFTER = 3000;
const dataLoaded = ref(false);
const fresh = computed(() => dataLoaded.value && imports.loaded);
const fromCache = ref(false);
/** Der Stand der Reise ist bekannt, frisch oder aus dem Speicher. */
const known = computed(() => fresh.value || fromCache.value);
const waited = ref(false);
const shown = ref(false);
/** Die Kacheln standen schon, bevor es Schritte gab: Diese kommen bei diesem Besuch darunter. */
const stepsBelow = ref(false);
/** Platz, den die Schritte aus dem Speicher einnehmen. Er bleibt, auch wenn der frische Stand mehr oder weniger hat. */
const slot = ref<HTMLElement | null>(null);
const slotHeight = ref(0);
const slotRows = ref<number>();
/** Fehlen die Urlaubstage beim Erscheinen noch, bekommen sie keine zweite Zeile. */
const leaveLate = ref(false);
const noSteps = computed(() => !steps.value.length && !imports.reading.length && !imports.failed.length);

watch(fresh, (ready) => { if (ready) shown.value = true; });
function showEarly() {
  leaveLate.value = !!detail.trip?.periods?.some((p) => !leaveCost.value?.periods.some((c) => c.periodId === p.id));
  shown.value = true;
}
async function showLastKnown() {
  waited.value = true;
  if (shown.value || !showCached()) return;
  fromCache.value = true;
  stepsBelow.value = noSteps.value;
  slotRows.value = Math.min(Math.max(steps.value.length, 1), 3);
  showEarly();
  await nextTick();
  slotHeight.value = slot.value?.offsetHeight ?? 0;
}
function showWithoutSteps() {
  if (shown.value) return;
  stepsBelow.value = true;
  showEarly();
}
const timers: ReturnType<typeof setTimeout>[] = [];
onMounted(() => {
  timers.push(setTimeout(() => void showLastKnown(), CACHE_AFTER), setTimeout(showWithoutSteps, GIVE_UP_AFTER));
  void load().then(() => { dataLoaded.value = true; });
});
onUnmounted(() => timers.forEach(clearTimeout));
const pay = useAction();
const markPaid = (paymentId: string) => pay.run(async () => {
  if (!await payWithUndo(tripId, paymentId, meStore.me?.userId ?? '')) await loadMoney();
});

/** Laufende Reise: der heutige Tag liegt zwischen Beginn und Ende. */
const running = computed(() => {
  const t = detail.trip;
  return !!t?.startDate && t.status !== 'IDEA' && t.startDate <= today && (t.endDate ?? t.startDate) >= today;
});
const SECTION_NAMES = TRIP_SECTIONS.map((s) => s.name);
const savingsOpen = ref(false);
/** Angaben für das Wetter; ohne Ort der Reise gibt es keins. */
const weather = computed(() => {
  const t = detail.trip;
  return t?.latitude != null && t.longitude != null ? { tripId, lat: t.latitude, lon: t.longitude, start: t.startDate, end: t.endDate } : null;
});
const statusOf = (name: TripSectionName) => sectionStatus(name, {
  today, currency: currency.value, budget: budget.value, stays: stays.value, routes: routes.value, activities: activities.value,
  deadlines: deadlines.value, packing: packing.value, people: detail.participants.length,
});

/** Hinflug und Rückflug (der erste und der letzte Flug); Zwischenflüge stehen unter Strecken. */
const flightCards = computed(() => {
  const f = routes.value.filter((r) => r.mode === 'FLIGHT').sort((a, b) => a.departureAt.localeCompare(b.departureAt));
  if (!f.length) return [];
  const out = [{ label: 'Hinflug', r: f[0] }];
  if (f.length > 1) out.push({ label: 'Rückflug', r: f[f.length - 1] });
  return out;
});
/** Am Computer bliebe die linke Spalte sonst leer: Die Bereiche stehen dort als Reiter im Kopf. */
const nothingToDo = computed(() => wide.value && known.value && !steps.value.length && !flightCards.value.length
  && !imports.reading.length && !imports.failed.length && !running.value && !['IDEA', 'RESERVED'].includes(detail.trip?.status ?? ''));
/** Karte am Computer, sobald es etwas zu zeigen gibt: das Reiseziel oder einen Ort aus Plan und Unterkunft. */
const mapReady = computed(() => wide.value && known.value && (detail.trip?.latitude != null
  || activities.value.some((a) => a.latitude != null) || stays.value.some((s) => s.latitude != null)));

</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div class="cols">
      <div>
        <RouterLink v-if="running" :to="{ name: 'trip-today', params: { id: tripId } }" class="card row mt-5 active:bg-fill">
          <span class="min-w-0 flex-1">
            <span class="block font-semibold">Heute</span>
            <span class="row-sub block">Tagesplan, Wetter und Stopps</span>
          </span>
          <RowChevron />
        </RouterLink>

        <!-- Bei einer Idee ist der Zeitraum die erste Entscheidung -->
        <TripPeriods v-if="shown && detail.trip?.status === 'IDEA'" :trip-id="tripId" :leave-cost="leaveCost" :one-line="leaveLate" @changed="loadLeaveCost" />

        <RouteLoader v-if="waited && !shown" />
        <!-- Ein Tipp hier (bezahlt, bestätigt, alle anzeigen) gibt den freigehaltenen Platz wieder frei -->
        <div v-if="shown && !stepsBelow" ref="slot" class="flow-root" :style="slotHeight ? { minHeight: `${slotHeight}px` } : undefined" @click="slotHeight = 0">
          <NextSteps :steps="steps" :imports="imports" :can-edit="canEdit" :paying="pay.pending.value" :shown="slotRows" @pay="markPaid" />
          <p v-if="slotHeight && noSteps" class="row-sub mt-4 px-4">Gerade ist nichts zu tun.</p>
        </div>
        <p v-if="pay.error.value" role="alert" class="error-text">{{ pay.error.value }}</p>

        <template v-if="shown">
          <div v-if="!wide" class="mt-4 grid grid-cols-2 gap-2">
            <nav aria-label="Bereiche" class="contents">
              <RouterLink v-for="name in SECTION_NAMES" :key="name" :to="{ name, params: { id: tripId } }" class="tile">
                <span class="block truncate font-semibold">{{ sectionTitle(name) }}</span>
                <span class="row-sub num block truncate" :class="{ '!text-danger': statusOf(name).warn }">{{ known || name === 'trip-people' ? statusOf(name).text : '…' }}</span>
              </RouterLink>
            </nav>
            <WeatherCard v-if="weather" tile v-bind="weather" />
            <button v-if="!loadError" type="button" class="tile" @click="savingsOpen = true">
              <span class="block font-semibold">Sparplan</span>
              <span class="row-sub num block truncate">{{ !known ? '…' : plan ? `${roundMoney(plan.savedAmount, currency)} von ${roundMoney(plan.targetAmount, currency)}` : 'noch keiner' }}</span>
            </button>
          </div>

          <NextSteps v-if="stepsBelow && known" :steps="steps" :imports="imports" :can-edit="canEdit" :paying="pay.pending.value" @pay="markPaid" />

          <TripPeriods v-if="detail.trip?.status === 'RESERVED'" :trip-id="tripId" :leave-cost="leaveCost" @changed="loadLeaveCost" />

          <section v-if="wide && flightCards.length" aria-label="Flüge">
            <p class="section-label">Flüge</p>
            <div class="group">
              <div v-for="c in flightCards" :key="c.r.id" class="row">
                <span class="min-w-0 flex-1 lg:flex lg:flex-row-reverse lg:items-center lg:gap-3">
                  <span class="chip chip-accent shrink-0">{{ c.label }}</span>
                  <span class="min-w-0 flex-1">
                    <span class="mt-1 block break-words lg:mt-0">{{ listPlaceLabel(c.r.from) }} <span aria-hidden="true">→ </span>{{ listPlaceLabel(c.r.to) }}</span>
                    <span class="row-sub num mt-0.5 block">{{ formatDate(c.r.departureDay, true) }} · {{ wallClock(c.r.departureAt) }} – {{ wallClock(c.r.arrivalAt) }}</span>
                  </span>
                </span>
              </div>
            </div>
          </section>

          <div v-if="nothingToDo" class="card mt-7 p-4">
            <p class="font-semibold">Gerade ist nichts zu tun</p>
            <p class="mt-1 text-[0.9375rem] text-muted">Hier stehen Zahlungen, offene Entscheidungen und deine Flüge, sobald es welche gibt.</p>
          </div>
        </template>
      </div>

      <div v-if="shown">
        <TripMapCard v-if="mapReady && detail.trip" :trip="detail.trip" :activities="activities" :stays="stays" :routes="routes" />

        <section v-if="wide && budget?.total.total" aria-label="Kosten">
          <h2 class="section-label">Kosten</h2>
          <RouterLink :to="{ name: 'trip-costs', params: { id: tripId } }" class="card block p-4 active:bg-fill">
            <span class="progress block" aria-hidden="true"><span class="block" :style="{ width: `${paidPercent(budget.total)}%` }"></span></span>
            <span class="num mt-2.5 flex flex-wrap justify-between gap-x-4 text-[0.9375rem]">
              <span>{{ roundMoney(budget.total.paid, currency) }} bezahlt</span>
              <span class="font-semibold">{{ roundMoney(budget.total.open, currency) }} offen</span>
            </span>
          </RouterLink>
        </section>

        <WeatherCard v-if="wide && weather" v-bind="weather" />

        <!-- Sparplan: selten gebraucht, klappt auf (Vereinfachung, #187); am Handy eine Kachel -->
        <details v-if="wide && !loadError" class="mt-4">
          <summary class="section-label cursor-pointer">Sparplan</summary>
          <SavingsPlan v-model="plan" :trip-id="tripId" :currency="currency" />
        </details>
      </div>
    </div>

    <Sheet v-if="savingsOpen" title="Sparplan" view @close="savingsOpen = false">
      <SavingsPlan v-model="plan" :trip-id="tripId" :currency="currency" />
    </Sheet>
    <TripAddSheet v-if="adding" :trip-id="tripId" :imports="imports" @close="adding = false" />
  </div>
</template>
