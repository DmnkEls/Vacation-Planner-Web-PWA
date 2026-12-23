<script setup lang="ts">
import DateField from '../components/DateField.vue';
import DateRangeField from '../components/DateRangeField.vue';
import { computed, onMounted, reactive, ref, watch } from 'vue';
import BookingReviews from '../components/BookingReviews.vue';
import { useRoute } from 'vue-router';
import { api, type BudgetDto, type RouteDto, type SavingsPlanDto, type TripDto, type TripLeaveCostDto, type TripPeriodDto } from '../api/client';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, formatMoney, formatRange, parseAmount, parseIsoDate, todayIso } from '../lib/format';
import { costItemInput, markPaymentPaid, openPayments, type OpenPayment } from '../lib/budget';
import { deleteEpoch, offerUndo } from '../lib/undoDelete';
import { periodLeaveLabel } from '../lib/leave';
import { listPlaceLabel, wallClock } from '../lib/routes';
import WeatherCard from '../components/WeatherCard.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import ReservePeriodSheet from '../components/ReservePeriodSheet.vue';
import InfoTip from '../components/InfoTip.vue';
import { displayCurrency, ensureRate, moneyWithDisplay } from '../lib/displayCurrency';

const route = useRoute();
const detail = useTripDetailStore();
const meStore = useMeStore();
const list = useTripsStore();
const tripId = String(route.params.id);
const plan = ref<SavingsPlanDto | null>(null);
const loadError = ref<string | null>(null);
const create = useAction();
const record = useAction();
const setup = reactive({ target: '', deadline: '' });
const deposit = ref('');

// Mögliche Zeiträume (#17): sammeln, bevorzugen, entfernen – bei Ideen und reservierten Reisen
const periodAction = useAction();
const periodForm = reactive({ start: '', end: '' });
/** Das Formular für einen neuen Zeitraum erscheint erst auf Klick. */
const periodFormOpen = ref(false);
const periodsOpen = computed(() => detail.trip?.status === 'IDEA' || detail.trip?.status === 'RESERVED');
const periods = computed(() => detail.trip?.periods ?? []);
// Reservieren (#18): bei einer Idee wählen, bei einer reservierten Reise verschiebt der Stern die Reservierung
const reserved = computed(() => detail.trip?.status === 'RESERVED');
const reserving = ref(false);
const movingTo = ref<TripPeriodDto | null>(null);
// Urlaubstage je Zeitraum (#33): was jeder Zeitraum an Urlaub kostet – mit den eigenen Einstellungen gerechnet.
const leaveCost = ref<TripLeaveCostDto | null>(null);
const leaveCostOf = (p: TripPeriodDto) => leaveCost.value?.periods.find((c) => c.periodId === p.id);
/** „4 Urlaubstage“ oder „4 Urlaubstage · sparsamster“ – leer, solange keine Kosten vorliegen. */
function periodLeaveText(p: TripPeriodDto): string {
  const cost = leaveCostOf(p);
  if (!cost) return '';
  return periodLeaveLabel(cost);
}

function periodLength(p: TripPeriodDto): string {
  const days = Math.round((parseIsoDate(p.endDate).getTime() - parseIsoDate(p.startDate).getTime()) / 864e5) + 1;
  return `${days} ${days === 1 ? 'Tag' : 'Tage'}`;
}
/** Aktion ausführen, Reise im Detail übernehmen und die Liste (Kalender, Trips) neu laden. */
async function changePeriod(request: () => Promise<TripDto | void>) {
  const result = await periodAction.run(request);
  if (result) detail.trip = result;
  if (result !== undefined) list.load();
  if (result !== undefined) void loadLeaveCost(); // die Zeiträume haben sich geändert
}
async function loadLeaveCost() {
  leaveCost.value = await api.tripLeaveCost(tripId).catch(() => null); // ohne Urlaubstage bleibt die Seite nutzbar
}
async function addPeriod() {
  // Erster Zeitraum ohne bevorzugten: gleich zum bevorzugten machen, damit die Idee einen Zeitraum hat
  const preferred = !periods.value.some((p) => p.preferred);
  await changePeriod(() => api.addPeriod(tripId, { startDate: periodForm.start, endDate: periodForm.end, preferred }));
  if (!periodAction.error.value) { Object.assign(periodForm, { start: '', end: '' }); periodFormOpen.value = false; }
}
function preferPeriod(p: TripPeriodDto) {
  return changePeriod(() => api.setPeriodPreferred(tripId, p.id, true));
}
function removePeriod(p: TripPeriodDto) {
  return changePeriod(() => api.removePeriod(tripId, p.id));
}
function starPeriod(p: TripPeriodDto) {
  // bei einer reservierten Reise gilt der neue Zeitraum sofort für alle: erst nachfragen
  if (reserved.value) {
    movingTo.value = p;
    return;
  }
  return preferPeriod(p);
}
async function moveReservation() {
  const p = movingTo.value;
  movingTo.value = null;
  if (p) await preferPeriod(p);
}

const currency = computed(() => detail.trip?.currency ?? 'EUR');
// Anzeigewährung (#110): Beträge in Reisewährung, bei fremder Währung mit Gegenwert („≈ …“)
const money = (n: number) => moneyWithDisplay(n, currency.value);
watch([currency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });
// Anstehende Zahlungen (#26): offene Zahlungen aller Kostenpositionen der Reise, nach Fälligkeit.
const budget = ref<BudgetDto | null>(null);
const upcoming = computed(() => (budget.value ? openPayments(budget.value) : []));
const pay = useAction();

/** Flüge der Reise: Hinflug und Rückflug (der erste und der letzte Flug); Zwischenflüge stehen unter Strecken. */
const flights = ref<RouteDto[]>([]);
const flightCards = computed(() => {
  const f = [...flights.value].sort((a, b) => a.departureAt.localeCompare(b.departureAt));
  if (!f.length) return [];
  const out = [{ label: 'Hinflug', r: f[0] }];
  if (f.length > 1) out.push({ label: 'Rückflug', r: f[f.length - 1] });
  return out;
});

async function load() {
  // Flüge sind eine Zugabe: fehlt die Abfrage, bleibt die Übersicht ohne diese Karten.
  api.listRoutes(tripId).then((rs) => { flights.value = rs.filter((r) => r.mode === 'FLIGHT'); }).catch(() => { flights.value = []; });
  try {
    const [savings, budgetOfTrip] = await Promise.all([api.getSavings(tripId), api.getBudget(tripId)]);
    plan.value = savings ?? null;
    budget.value = budgetOfTrip;
    loadError.value = null;
    void loadLeaveCost();
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

/** Markiert eine offene Zahlung als geleistet – über die Position, zu der sie gehört. */
async function markUpcomingPaid(p: OpenPayment) {
  const item = budget.value?.items.find((i) => i.id === p.itemId);
  if (!item) return;
  const input = markPaymentPaid(item, p.paymentId, todayIso(), meStore.me?.userId ?? '');
  if (!input) return;
  const res = await pay.run(() => api.replaceCostItem(tripId, item.id, input));
  if (res) offerUndo(`${item.title}: Zahlung als bezahlt markiert`, () => api.replaceCostItem(tripId, item.id, costItemInput(item)));
}
// Nach „bezahlt“ und nach „Rückgängig“ neu laden
watch(deleteEpoch, async () => { budget.value = await api.getBudget(tripId).catch(() => budget.value); });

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

    <!-- Buchung importieren (#114): importierte Einträge kurz prüfen -->
    <BookingReviews class="mt-5" :trip-id="tripId" :can-edit="detail.canEdit" @imported="load" />

    <WeatherCard
      v-if="detail.trip && detail.trip.latitude != null && detail.trip.longitude != null"
      :trip-id="tripId" :lat="detail.trip.latitude" :lon="detail.trip.longitude"
      :start="detail.trip.startDate" :end="detail.trip.endDate"
    />

    <section v-if="flightCards.length" class="mt-5" aria-label="Flüge">
      <p class="section-label">Flüge</p>
      <div class="group">
        <div v-for="c in flightCards" :key="c.r.id" class="row">
          <span class="min-w-0 flex-1">
            <span class="chip chip-accent">{{ c.label }}</span>
            <span class="mt-1 block break-words">{{ listPlaceLabel(c.r.from) }} <span aria-hidden="true">→ </span>{{ listPlaceLabel(c.r.to) }}</span>
            <span class="row-sub num mt-0.5 block">{{ formatDate(c.r.departureDay, true) }} · {{ wallClock(c.r.departureAt) }} – {{ wallClock(c.r.arrivalAt) }}</span>
          </span>
        </div>
      </div>
    </section>

    <!-- Mögliche Zeiträume (#17): bei Ideen und reservierten Reisen -->
    <template v-if="detail.trip && periodsOpen">
      <p class="section-label">Mögliche Zeiträume</p>
      <div v-if="periods.length" class="group">
        <div v-for="p in periods" :key="p.id" class="row gap-2">
          <button
            v-if="detail.canEdit"
            class="btn btn-plain !min-h-[44px] !px-1.5"
            :aria-pressed="p.preferred"
            :aria-label="`${formatRange(p.startDate, p.endDate)} ${reserved ? 'reservieren' : 'bevorzugen'}`"
            :disabled="periodAction.pending.value || p.preferred"
            @click="starPeriod(p)"
          >
            <span class="text-[1.25rem] leading-none" aria-hidden="true">{{ p.preferred ? '★' : '☆' }}</span>
          </button>
          <div class="min-w-0 flex-1">
            <p class="num">{{ formatRange(p.startDate, p.endDate) }}</p>
            <p class="row-sub">
              {{ p.preferred ? `${reserved ? 'Reservierter' : 'Bevorzugter'} Zeitraum · ${periodLength(p)}` : periodLength(p) }}
              <!-- Urlaubstage je Zeitraum (#33): gerechnet mit den eigenen Einstellungen, der sparsamste ist markiert -->
              <template v-if="periodLeaveText(p)"> · {{ periodLeaveText(p) }}</template>
            </p>
          </div>
          <button
            v-if="detail.canEdit && !(p.preferred && reserved)"
            class="btn btn-plain !min-h-[44px] shrink-0 !px-1.5 text-danger"
            :aria-label="`${formatRange(p.startDate, p.endDate)} entfernen`"
            :disabled="periodAction.pending.value"
            @click="removePeriod(p)"
          >
            <span class="text-[1.125rem] leading-none" aria-hidden="true">✕</span>
          </button>
        </div>
      </div>
      <p v-else class="row-sub px-4">{{ detail.canEdit ? 'Noch kein Zeitraum – sammle unten ein paar Möglichkeiten.' : 'Noch kein Zeitraum.' }}</p>
      <p v-if="periodAction.error.value" class="error-text">{{ periodAction.error.value }}</p>

      <div v-if="detail.canEdit && detail.trip.status === 'IDEA' && periods.length" class="p-3">
        <button class="btn btn-primary btn-block" :disabled="periodAction.pending.value" @click="reserving = true">
          Zeitraum reservieren
        </button>
      </div>

      <div v-if="detail.canEdit && !periodFormOpen" class="p-3">
        <button class="btn btn-block" :class="periods.length ? 'btn-tinted' : 'btn-primary'" aria-controls="new-period" :aria-expanded="periodFormOpen" @click="periodFormOpen = true">Zeitraum hinzufügen</button>
      </div>
      <form v-if="detail.canEdit && periodFormOpen" id="new-period" class="group mt-3" @submit.prevent="addPeriod">
        <p class="section-label">Neuer Zeitraum</p>
        <div class="row gap-3"><span class="shrink-0">Zeitraum</span>
          <DateRangeField v-model:start="periodForm.start" v-model:end="periodForm.end" title="Neuer Zeitraum" />
        </div>
        <div class="p-3 grid gap-2">
          <button type="submit" class="btn btn-tinted btn-block" :disabled="periodAction.pending.value || !periodForm.start || !periodForm.end">Zeitraum speichern</button>
          <button type="button" class="btn btn-plain btn-block" @click="periodFormOpen = false">Abbrechen</button>
        </div>
      </form>
      <p v-if="detail.canEdit" class="row-sub mt-2 px-4">
        <template v-if="reserved">
          Der Stern verschiebt die Reservierung auf diesen Zeitraum – er gilt dann bei allen Teilnehmern als belegt.
          Alternativen lassen sich entfernen, der reservierte Zeitraum nicht.
        </template>
        <template v-else>
          Der Stern macht einen Zeitraum zum bevorzugten – er steht dann auf der Reise. Beim Reservieren bleibt er, die anderen bleiben als Alternativen.
        </template>
      </p>
    </template>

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
          <input v-model="deposit" aria-label="Einzahlung" inputmode="decimal" placeholder="Betrag, z. B. 50,00" class="field num rounded-xl bg-fill" @keyup.enter="addDeposit" />
          <button class="btn btn-primary shrink-0" :disabled="record.pending.value || !deposit" @click="addDeposit">Einzahlen</button>
        </div>
      </div>
      <p v-if="record.error.value" class="error-text">{{ record.error.value }}</p>
    </template>

    </details>
    <!-- Anstehende Zahlungen (#26): offene Zahlungen aller Kostenpositionen, nach Fälligkeit -->
    <template v-if="upcoming.length">
      <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Anstehende Zahlungen<InfoTip term="upcomingPayments" /></p>
      <div class="group">
        <div v-for="p in upcoming" :key="p.paymentId">
          <!-- Titel + Betrag in der ersten Zeile (Betrag oben ausgerichtet), Sub-Zeile über die volle Breite – so bricht „fällig …" nicht um -->
          <div class="row flex-wrap items-start gap-x-2 gap-y-0.5">
            <p class="min-w-0 flex-1 line-clamp-2">{{ p.title }}</p>
            <!-- Betrag in Reiserwährung wie auf der Kosten-Seite; Originalbetrag in Klammern -->
            <span class="num shrink-0 font-medium">{{ money(p.amountInTripCurrency) }}<span v-if="p.currency !== currency"> ({{ formatMoney(p.amount, p.currency) }})</span></span>
            <p class="row-sub basis-full"><template v-if="p.count > 1">Zahlung {{ p.index }} von {{ p.count }} · </template>fällig {{ formatDate(p.date, true) }}</p>
          </div>
          <!-- Aktion als eigene Schaltfläche unter der Zeile: „Bezahlt“ in der Zeile las sich als Status -->
          <div v-if="detail.canEdit" class="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 pb-3">
            <button
              class="btn btn-tinted"
              :aria-label="`Als bezahlt markieren – ${p.title}, fällig am ${formatDate(p.date, true)}`"
              :disabled="pay.pending.value"
              @click="markUpcomingPaid(p)"
            >
              Als bezahlt markieren
            </button>
            <InfoTip term="costsMarkPaid" />
          </div>
        </div>
      </div>
      <p v-if="pay.error.value" class="error-text">{{ pay.error.value }}</p>
    </template>
    <!-- Zeitraum reservieren (#18); Rückfrage, bevor die Reservierung auf einen anderen Zeitraum wandert -->
    <ReservePeriodSheet v-if="reserving" :trip-id="tripId" @close="reserving = false" />
    <ConfirmSheet
      v-if="movingTo"
      title="Reservierung verschieben?"
      variant="primary"
      :message="`Der Zeitraum ${formatRange(movingTo.startDate, movingTo.endDate)} gilt ab sofort bei allen Teilnehmern als belegt. Der bisher reservierte Zeitraum wird wieder frei.`"
      confirm-label="Reservierung verschieben"
      :pending="periodAction.pending.value"
      :error="periodAction.error.value"
      @confirm="moveReservation"
      @close="movingTo = null; periodAction.error.value = null"
    />
  </div>
</template>
