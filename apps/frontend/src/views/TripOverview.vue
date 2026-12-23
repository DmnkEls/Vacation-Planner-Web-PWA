<script setup lang="ts">
// Übersicht einer Reise: was als Nächstes ansteht, darunter die Bereiche mit ihrem Stand, dann Flüge, Wetter, Sparplan.
// Am Computer stehen die Bereiche als Reiter im Kopf (TripLayout). Dafür zeigt die rechte Spalte Karte und Kosten.
import { computed, defineAsyncComponent, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import {
  api, type AccommodationOptionDto, type ActivityDto, type BudgetDto, type DeadlineDto, type PackingItemDto, type RouteDto, type SavingsPlanDto,
} from '../api/client';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useBookingImports } from '../lib/useBookingImports';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, parseAmount, todayIso } from '../lib/format';
import { displayCurrency, ensureRate, moneyWithDisplay } from '../lib/displayCurrency';
import { nextSteps } from '../lib/nextSteps';
import { payWithUndo } from '../lib/payments';
import { listPlaceLabel, wallClock } from '../lib/routes';
import { paidPercent } from '../lib/costView';
import { roundMoney, sectionStatus, sectionTitle, TRIP_GROUPS, type TripSectionName } from '../lib/tripSections';
import { deleteEpoch } from '../lib/undoDelete';
import { useWide } from '../lib/useWide';
import DateField from '../components/DateField.vue';
import InfoTip from '../components/InfoTip.vue';
import NextSteps from '../components/NextSteps.vue';
import RowChevron from '../components/RowChevron.vue';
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
// Anzeigewährung (#110): Beträge in Reisewährung, bei fremder Währung mit Gegenwert („≈ …“)
const money = (n: number) => moneyWithDisplay(n, currency.value);
watch([currency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });

const loadError = ref<string | null>(null);
const budget = ref<BudgetDto | null>(null);
const stays = ref<AccommodationOptionDto[]>([]);
const routes = ref<RouteDto[]>([]);
const activities = ref<ActivityDto[]>([]);
const deadlines = ref<DeadlineDto[]>([]);
const packing = ref<PackingItemDto[]>([]);
const plan = ref<SavingsPlanDto | null>(null);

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
// „Als Nächstes“ steht über den Bereichen. Beides erscheint zusammen, damit nichts unter dem Finger wegrutscht; dauert
// das Laden länger, kommen die Bereiche schon vorher.
const dataLoaded = ref(false);
const waited = ref(false);
onMounted(() => {
  setTimeout(() => { waited.value = true; }, 400);
  void load().then(() => { dataLoaded.value = true; });
});
useReloadOnSync(load);
watch(deleteEpoch, () => { void loadMoney().catch(() => undefined); }); // nach „bezahlt“ und nach „Rückgängig“

/** Archivierte Reisen sind schreibgeschützt (#15). */
const canEdit = computed(() => detail.canEdit && detail.trip?.status !== 'ARCHIVED');
const imports = reactive(useBookingImports({ tripId, upload: () => canEdit.value, onImported: load }));
const steps = computed(() => (detail.trip ? nextSteps({
  trip: detail.trip, today, budget: budget.value, stays: stays.value, checking: imports.checking, reviews: imports.reviews,
}) : []));
const stepsReady = computed(() => dataLoaded.value && imports.loaded);
const pay = useAction();
const markPaid = (paymentId: string) => pay.run(async () => {
  if (!await payWithUndo(tripId, paymentId, meStore.me?.userId ?? '')) await loadMoney();
});

/** Laufende Reise: der heutige Tag liegt zwischen Beginn und Ende. */
const running = computed(() => {
  const t = detail.trip;
  return !!t?.startDate && t.status !== 'IDEA' && t.startDate <= today && (t.endDate ?? t.startDate) >= today;
});
const statusOf = (name: TripSectionName) => sectionStatus(name, {
  today, currency: currency.value, budget: budget.value, stays: stays.value, routes: routes.value.length, activities: activities.value.length,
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
const nothingToDo = computed(() => wide.value && stepsReady.value && !steps.value.length && !flightCards.value.length
  && !imports.reading.length && !imports.failed.length && !running.value && !['IDEA', 'RESERVED'].includes(detail.trip?.status ?? ''));
/** Karte am Computer, sobald es etwas zu zeigen gibt: das Reiseziel oder einen Ort aus Plan und Unterkunft. */
const mapReady = computed(() => wide.value && dataLoaded.value && (detail.trip?.latitude != null
  || activities.value.some((a) => a.latitude != null) || stays.value.some((s) => s.latitude != null)));

const create = useAction();
const record = useAction();
const setup = reactive({ target: '', deadline: '' });
const deposit = ref('');
async function createPlan() {
  const target = parseAmount(setup.target);
  if (target === null) { create.error.value = 'Bitte einen gültigen Zielbetrag eingeben, z. B. 1.200,00.'; return; }
  const res = await create.run(() => api.upsertSavings(tripId, { targetAmount: target, deadline: setup.deadline }));
  if (res) plan.value = res;
}
async function addDeposit() {
  const amount = parseAmount(deposit.value);
  if (!plan.value) return;
  if (amount === null) { record.error.value = 'Bitte einen gültigen Betrag eingeben.'; return; }
  const planId = plan.value.id;
  const res = await record.run(() => api.recordSavings(planId, amount));
  if (res) { plan.value = res; deposit.value = ''; }
}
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
        <TripPeriods v-if="detail.trip?.status === 'IDEA'" :trip-id="tripId" />

        <NextSteps v-if="stepsReady" :steps="steps" :imports="imports" :can-edit="canEdit" :paying="pay.pending.value" @pay="markPaid" />
        <p v-if="pay.error.value" role="alert" class="error-text">{{ pay.error.value }}</p>

        <template v-if="stepsReady || waited">
          <nav v-if="!wide" aria-label="Bereiche">
            <template v-for="g in TRIP_GROUPS" :key="g.label">
              <h2 class="section-label">{{ g.label }}</h2>
              <ul class="group">
                <li v-for="name in g.names" :key="name">
                  <RouterLink :to="{ name, params: { id: tripId } }" class="row active:bg-fill">
                    <span class="min-w-0 flex-1">{{ sectionTitle(name) }}</span>
                    <span v-if="statusOf(name)" class="num text-right text-[0.9375rem]" :class="statusOf(name)!.warn ? 'text-danger' : 'text-muted'">{{ statusOf(name)!.text }}</span>
                    <RowChevron />
                  </RouterLink>
                </li>
              </ul>
            </template>
          </nav>

          <TripPeriods v-if="detail.trip?.status === 'RESERVED'" :trip-id="tripId" />

          <section v-if="flightCards.length" aria-label="Flüge">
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

      <div v-if="stepsReady || waited">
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

        <WeatherCard
          v-if="detail.trip && detail.trip.latitude != null && detail.trip.longitude != null" :folded="!wide"
          :trip-id="tripId" :lat="detail.trip.latitude" :lon="detail.trip.longitude"
          :start="detail.trip.startDate" :end="detail.trip.endDate"
        />

        <!-- Sparplan: selten gebraucht, klappt auf (Vereinfachung, #187) -->
        <details class="mt-4">
          <summary class="section-label cursor-pointer">Sparplan</summary>
        <!-- Sparplan anlegen -->
        <template v-if="!plan && !loadError">
          <div class="group">
            <div class="row">
              <label for="savings-target" class="min-w-0 flex-1">Zielbetrag</label>
              <InfoTip term="savingsTarget" />
              <input id="savings-target" v-model="setup.target" aria-label="Zielbetrag" inputmode="decimal" placeholder="z. B. 1.200,00" class="num w-36 bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
            </div>
            <label class="row gap-3"><span class="flex-1">Deadline</span>
              <DateField v-model="setup.deadline" title="Deadline" />
            </label>
            <div class="p-3"><button class="btn btn-primary btn-block" :disabled="create.pending.value || !setup.target || !setup.deadline" @click="createPlan">Plan erstellen</button></div>
          </div>
          <p v-if="create.error.value" class="error-text">{{ create.error.value }}</p>
          <p v-else class="row-sub mt-2 px-4">Aus Ziel und Deadline berechnen wir deine Monatsrate.</p>
        </template>

        <!-- Sparplan-Übersicht -->
        <template v-else-if="plan">
          <p class="section-label">Dein Sparplan</p>
          <div class="card p-5">
            <p class="row-sub uppercase tracking-wide">Gespart</p>
            <p class="num mt-1 text-[2.5rem] font-bold leading-none tracking-tight">{{ money(plan.savedAmount) }}</p>
            <p class="row-sub mt-1 flex flex-wrap items-center gap-x-1.5">von {{ money(plan.targetAmount) }}<InfoTip term="savingsTarget" /></p>
            <div class="progress mt-4" role="progressbar" aria-label="Sparfortschritt" :aria-valuenow="Math.round(plan.progress * 100)" aria-valuemin="0" aria-valuemax="100">
              <div :style="{ width: Math.min(100, Math.round(plan.progress * 100)) + '%' }"></div>
            </div>
            <div class="mt-4 grid grid-cols-2 gap-4">
              <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.remaining) }}</p><p class="row-sub">noch offen</p></div>
              <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.monthlyRate) }}</p><p class="row-sub flex flex-wrap items-center gap-x-1.5">pro Monat<InfoTip term="savingsMonthly" /></p></div>
            </div>
            <p class="row-sub mt-4">Deadline {{ formatDate(plan.deadline, true) }}</p>
            <p v-if="plan.goalReached" class="mt-3 rounded-xl bg-success/15 px-4 py-3 text-center text-[0.9375rem] font-semibold text-success">Ziel erreicht</p>
          </div>

          <div v-if="!plan.goalReached" class="group mt-3">
            <div class="flex items-center gap-2 p-3">
              <input v-model="deposit" aria-label="Einzahlung" inputmode="decimal" placeholder="Betrag, z. B. 50,00" class="field num" @keyup.enter="addDeposit" />
              <button class="btn btn-primary shrink-0" :disabled="record.pending.value || !deposit" @click="addDeposit">Einzahlen</button>
            </div>
          </div>
          <p v-if="record.error.value" class="error-text">{{ record.error.value }}</p>
        </template>

        </details>
      </div>
    </div>

    <TripAddSheet v-if="adding" :trip-id="tripId" :imports="imports" @close="adding = false" />
  </div>
</template>
