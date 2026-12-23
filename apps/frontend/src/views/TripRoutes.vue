<script setup lang="ts">
// Strecken einer Reise (#21): Anreise, Abreise und Wege unterwegs, gruppiert nach Abfahrtstag.
// Alle Teilnehmer lesen; OWNER und EDITOR legen Strecken an, ändern und löschen sie.
// Zeiten sind die Ortszeiten am jeweiligen Ort; der Tagesplan führt jede Strecke an ihrem Abfahrts- und Ankunftstag.
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import BookingReviews from '../components/BookingReviews.vue';
import { useOpenNew } from '../lib/useOpenNew';
import { useRoute } from 'vue-router';
import { api, type AccommodationOptionDto, type AirportDto, type DrivingRouteDto, type FlightStatusDto, type RouteCostDto, type RouteDto, type RoutePlaceDto } from '../api/client';
import { cruiseDay, shipDayLabel } from '../lib/dayPlace';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { formatDate, formatMoney, parseIsoDate } from '../lib/format';
import { distanceM } from '../lib/tripMap';
import { loadHomeAddress, MAX_TRANSFER_M, staysOn, transferDestination } from '../lib/homeAddress';
import TransferOptions from '../components/TransferOptions.vue';
import AddressSearch from '../components/AddressSearch.vue';
import { kmText, longerThanPlanned, minutesText, suggestedArrival } from '../lib/driving';
import { useDriving } from '../lib/useDriving';
import {
  MODE_LABELS, ROUTE_VIEWS, SHIFTS, TRAVEL_MODES, browserZone, costLabel, dayKindLabel, durationLabel,
  emptyRouteForm, inView, legLabel, listPlaceLabel, offsetMinutes, planDays, placeLabel, missingReturnHint, flightBadge, shiftedTime, statusByRoute, routeFormOf, shiftLabel, toRouteInput, wallClock,
  wallDate, type RouteForm, type RouteView,
} from '../lib/routes';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useTripDetailStore } from '../stores/tripDetail';
import RateSuggestion from '../components/RateSuggestion.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import Sheet from '../components/Sheet.vue';

const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const routes = ref<RouteDto[]>([]);
// Kilometer und Fahrzeit der Autofahrten (#78)
const driving = useDriving(routes);
// Unterkünfte für die Transfer-Vorschläge am Ankunftsort (#212); Fehler lassen die Liste leer.
const stays = ref<AccommodationOptionDto[]>([]);
const loadError = ref<string | null>(null);
const act = useAction();

const tripCurrency = computed(() => detail.trip?.currency ?? 'EUR');
const canEdit = computed(() => detail.canEdit);

/** Schiffsstrecke an einem Tag nach der Abfahrt: dann steht an diesem Tag nur, wo das Schiff ist. */
const shipOnDay = (r: RouteDto, day: string) => r.mode === 'FERRY' && day !== r.departureDay;

/** Wo das Schiff an diesem Tag ist – aus dem Hafenplan der Unterkunft. */
function shipDayText(r: RouteDto, day: string): string {
  return shipDayLabel(cruiseDay(stays.value, day), day === r.arrivalDay);
}

async function load() {
  loadError.value = null;
  try {
    routes.value = await api.listRoutes(tripId);
    stays.value = await api.listAccommodation(tripId).catch(() => []);
  } catch (e) {
    loadError.value = (e as Error).message;
  }
  stays.value = await api.listAccommodation(tripId).catch(() => []);
}

// Meine Adresse (nur auf diesem Gerät): Start des Hinflugs und Ziel des Rückflugs, wenn sie näher liegt als die Unterkunft.
const home = ref(loadHomeAddress());

/** Ziel des Transfers vom Ankunftsort: zu Hause oder die nächste Unterkunft. Schiffe, Autofahrten (das Auto ist ja da) und Strecken über 300 km fallen weg. */
function transferTarget(r: RouteDto) {
  const to = { lat: r.to.latitude, lon: r.to.longitude };
  if (r.mode === 'FERRY' || r.mode === 'CAR' || to.lat == null || to.lon == null) return null;
  const dest = transferDestination({ lat: to.lat, lon: to.lon }, staysOn(stays.value, wallDate(r.arrivalAt)), home.value);
  if (!dest) return null;
  return { from: { lat: to.lat, lon: to.lon }, to: { lat: dest.lat, lon: dest.lon }, name: dest.name };
}

/** Der früheste Flug der Reise: sein Abflugort liegt, wenn die Adresse gesetzt ist, am Start von zu Hause. */
const firstFlightId = computed(() => {
  const flights = routes.value.filter((x) => x.mode === 'FLIGHT');
  if (!flights.length) return null;
  return flights.reduce((a, b) => (Date.parse(b.departureAt) < Date.parse(a.departureAt) ? b : a)).id;
});

/** Hinflug: Transfer von zu Hause zum Abflugort – nur, wenn die Adresse gesetzt ist und der Weg kurz ist. */
function homeDeparture(r: RouteDto) {
  const h = home.value;
  const from = r.from;
  if (!h || r.id !== firstFlightId.value || from.latitude == null || from.longitude == null) return null;
  if (distanceM({ lat: h.latitude, lon: h.longitude }, { lat: from.latitude, lon: from.longitude }) > MAX_TRANSFER_M) return null;
  return { name: 'Zu Hause', lat: h.latitude, lon: h.longitude };
}

/** Weg zum Abfahrtsort (#17): am ersten Flug von zu Hause, sonst von der nächsten Unterkunft, die schon bezogen ist. */
function departureOrigin(r: RouteDto) {
  const fromHome = homeDeparture(r);
  if (fromHome) return fromHome;
  const from = r.from;
  if (r.mode === 'FERRY' || r.mode === 'CAR' || from.latitude == null || from.longitude == null) return null;
  const day = wallDate(r.departureAt);
  const used = stays.value.filter((s) => !s.stay.checkInDate || s.stay.checkInDate < day);
  return transferDestination({ lat: from.latitude, lon: from.longitude }, staysOn(used, day), null);
}

/** „Vom Flughafen zu Casa Azul“, „Von zu Hause zum Flughafen“ */
function transferTitle(r: RouteDto, name: string, toDeparture: boolean): string {
  const atHome = name === 'Zu Hause';
  if (toDeparture) return `${atHome ? 'Von zu Hause' : `Von ${name}`} zum ${r.mode === 'FLIGHT' ? 'Flughafen' : 'Abfahrtsort'}`;
  return `Vom ${r.mode === 'FLIGHT' ? 'Flughafen' : 'Ankunftsort'} ${atHome ? 'nach Hause' : `zu ${name}`}`;
}

// Flugstatus (#159): kommt getrennt, damit die Liste nie auf den Anbieter wartet; Fehler bleiben leise – der Plan gilt weiter.
const flightStatus = ref<Map<string, FlightStatusDto>>(new Map());
async function loadFlightStatus() {
  try {
    flightStatus.value = statusByRoute(await api.flightStatus(tripId));
  } catch {
    /* ohne Status zeigt die Strecke nur ihre eingetragenen Zeiten */
  }
}
const statusOf = (r: RouteDto) => flightStatus.value.get(r.id) ?? null;
const badgeOf = (r: RouteDto) => { const s = statusOf(r); return s ? flightBadge(s) : null; };
function shiftLines(r: RouteDto): string[] {
  const s = statusOf(r);
  if (!s) return [];
  return [shiftedTime('Abflug', s.plannedDeparture, s.expectedDeparture), shiftedTime('Ankunft', s.plannedArrival, s.expectedArrival)]
    .filter((x): x is string => !!x);
}
const loadAll = async () => { await load(); void loadFlightStatus(); };
onMounted(loadAll);
useReloadOnSync(loadAll);
const onVisible = () => { if (document.visibilityState === 'visible') void loadFlightStatus(); };
onMounted(() => document.addEventListener('visibilitychange', onVisible));
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisible));

// --- Tagesplan: Anreise, Wege unterwegs, Abreise ---
const view = ref<RouteView>('ALL');
const days = computed(() => planDays(routes.value, detail.trip?.endDate).filter((d) => inView(d, view.value)));
const total = computed(() => Math.round(routes.value.reduce((s, r) => s + (r.cost?.amountInTripCurrency ?? 0), 0) * 100) / 100);
const hasCosts = computed(() => routes.value.some((r) => r.cost));

const summary = computed(() => {
  const parts: string[] = [];
  if (hasCosts.value) parts.push(`Kosten ${formatMoney(total.value, tripCurrency.value)}`);
  const all = planDays(routes.value, detail.trip?.endDate);
  if (all.length > 1 && all[all.length - 1].isDeparture) parts.push(`Anreise ${formatDate(all[0].day, true)} · Abreise ${formatDate(all[all.length - 1].day, true)}`);
  else if (all.length > 1) parts.push(`Anreise ${formatDate(all[0].day, true)}`);
  else if (all.length === 1) parts.push(`${dayKindLabel(all[0])} am ${formatDate(all[0].day, true)}`);
  return parts.join(' · ');
});

// „Abreise“ nur anbieten, wenn es eine gibt (sonst führt der Chip ins Leere).
const visibleViews = computed(() => ROUTE_VIEWS.filter((v) => v.value !== 'DEPARTURE' || planDays(routes.value, detail.trip?.endDate).some((d) => d.isDeparture)));

watch(visibleViews, (list) => { if (!list.some((v) => v.value === view.value)) view.value = 'ALL'; });

const returnHint = computed(() => missingReturnHint(planDays(routes.value, detail.trip?.endDate), detail.trip?.endDate, (d) => formatDate(d, true)));

function dayTitle(day: string): string {
  const weekday = parseIsoDate(day).toLocaleDateString('de-DE', { weekday: 'long' });
  return `${weekday}, ${formatDate(day, true)}`;
}

function subline(r: RouteDto): string {
  const d = driving.value.get(r.id);
  const km = d && d.source !== 'LINE' ? kmText(d.meters) : null;
  return [r.number, durationLabel(r), km, costLabel(r.cost, tripCurrency.value)].filter(Boolean).join(' · ');
}

// --- Details ---
const openId = ref<string | null>(null);
const current = computed(() => routes.value.find((r) => r.id === openId.value) ?? null);
const deleting = ref<RouteDto | null>(null);
const deleteAct = useAction();

/** Ort im Detail: Flughäfen aus dem Verzeichnis mit Code, Name und Stadt. */
function placeText(p: RoutePlaceDto): string {
  return p.resolved ? [p.code, p.name, p.city].filter(Boolean).join(' · ') : placeLabel(p);
}

/** Ein Flughafencode, den das Verzeichnis nicht kennt: Name und Stadt wurden frei eingetragen. */
function unresolved(p: RoutePlaceDto): boolean {
  return !!p.code && !p.resolved;
}

/** Kalendertage zwischen Abfahrt und Ankunft, je Ortszeit (0 = am selben Tag; negativ = Ankunft am Vortag, Datumsgrenze). */
function daysLater(r: RouteDto): number {
  return Math.round((parseIsoDate(r.arrivalDay).getTime() - parseIsoDate(r.departureDay).getTime()) / 86_400_000);
}

function spansZones(r: RouteDto): boolean {
  return offsetMinutes(r.departureAt) !== offsetMinutes(r.arrivalAt);
}

function timeText(iso: string, route: RouteDto): string {
  const clock = `${wallClock(iso)} Uhr`;
  // Weicht das Datum am Ankunftsort vom Abfahrtstag ab, steht es dabei („06:00 Uhr am 15. Jun.").
  return wallDate(iso) === route.departureDay ? clock : `${clock} am ${formatDate(wallDate(iso), true)}`;
}

function arrivalText(route: RouteDto): string {
  return timeText(route.arrivalAt, route);
}

function costText(cost: RouteCostDto): string {
  const own = formatMoney(cost.amount, cost.currency);
  if (cost.currency === tripCurrency.value) return own;
  const rate = cost.exchangeRate === 1 ? '' : ` · Kurs 1 ${cost.currency} = ${cost.exchangeRate} ${tripCurrency.value}`;
  return `${formatMoney(cost.amountInTripCurrency, tripCurrency.value)} · erfasst ${own}${rate}`;
}

const doDelete = () => {
  const r = deleting.value;
  if (!r) return;
  void deleteAct.run(async () => {
    await api.removeRoute(tripId, r.id);
    routes.value = routes.value.filter((x) => x.id !== r.id);
    deleting.value = null;
    openId.value = null;
  });
};

// --- Formular: anlegen und ersetzen ---
const ENDS = ['from', 'to'] as const;
type End = (typeof ENDS)[number];

const editing = ref<RouteDto | 'new' | null>(null);
const formError = ref<string | null>(null);
/** Ende der Strecke, an dessen Feld die Meldung steht; null: sie steht über dem Knopf. */
const errorAt = ref<'from' | 'to' | null>(null);
const saving = ref(false);
const form = reactive<RouteForm>(emptyRouteForm('EUR'));
const isFlight = computed(() => form.mode === 'FLIGHT');
const currencies = computed(() => {
  const own = tripCurrency.value.toUpperCase();
  return [own, ...COMMON_CURRENCIES.filter((c) => c !== own)];
});
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
/** Selten Gebrauchtes klappt auf: Zeitzone, Buchungsdetails, Kosten. Beim Bearbeiten öffnet sich, was schon ausgefüllt ist. */
const moreOpen = ref(false);
const hasExtras = computed(() => !!(form.shift || form.bookingReference.trim() || form.seat.trim() || form.luggage.trim()
  || form.link.trim() || form.amount.trim() || form.exchangeRate.trim() || form.notes.trim()
  || form.currency !== tripCurrency.value));
const showExtras = computed(() => moreOpen.value || (editing.value !== 'new' && hasExtras.value));
watch(editing, () => { moreOpen.value = false; });

/** Flughafen-Verzeichnis: bekannten Code zeigt das Formular sofort mit Namen; unbekannte bleiben frei erfassbar. */
const found = reactive<Record<End, AirportDto | 'unknown' | null>>({ from: null, to: null });
const lookupNote = ref<string | null>(null);
const lookupSeq: Record<End, number> = { from: 0, to: 0 };

function airportOf(end: End): AirportDto | null {
  const f = found[end];
  return f && f !== 'unknown' ? f : null;
}

async function lookup(end: End) {
  const code = form[`${end}Code`].trim().toUpperCase();
  found[end] = null;
  lookupNote.value = null;
  const mine = ++lookupSeq[end];
  if (!/^[A-Z]{3}$/.test(code)) return;
  try {
    const airport = await api.findAirport(code);
    if (mine === lookupSeq[end]) found[end] = airport;
  } catch (e) {
    if (mine !== lookupSeq[end]) return;
    if ((e as Error).message.includes('nicht im Verzeichnis')) found[end] = 'unknown';
    else {
      // Netz oder Server: beim Sichern löst das Backend bekannte Codes trotzdem auf
      lookupNote.value = 'Flughafen-Verzeichnis gerade nicht erreichbar – bekannte Codes werden beim Sichern aufgelöst.';
    }
  }
}

/** Vergisst den Treffer eines Felds. Eine noch laufende Anfrage für den alten Code läuft damit ins Leere. */
function forget(end: End) {
  found[end] = null;
  lookupSeq[end] += 1;
}

// Ändert sich ein Code, verliert nur dieses Feld seinen Treffer; das andere behält seinen.
// (Früher fielen beide weg, sobald man im zweiten Feld weitertippte.)
watch([() => form.fromCode, () => form.toCode], ([from, to], [oldFrom, oldTo]) => {
  if (from !== oldFrom) forget('from');
  if (to !== oldTo) forget('to');
  lookupNote.value = null;
});

// Ein Wechsel der Verkehrsart blendet die Codefelder ein oder aus: beide Treffer passen dann nicht mehr.
watch(isFlight, () => {
  forget('from');
  forget('to');
  lookupNote.value = null;
});

/** Name von Hand geändert: Die Koordinaten des alten Orts passen nicht mehr. */
function typedPlace(end: End, name: string) {
  form[`${end}Name`] = name;
  form[`${end}At`] = null;
}
function pickedPlace(end: End, hit: { latitude: number; longitude: number }) {
  form[`${end}At`] = { latitude: hit.latitude, longitude: hit.longitude };
  form[`${end}City`] = ''; // steht schon in der Adresse
}

// Autofahrt mit bekannten Orten: Strecke und Fahrzeit zeigen, die Ankunft nur auf Wunsch übernehmen (#78).
const formDrive = ref<DrivingRouteDto | null>(null);
let driveSeq = 0;
watch(() => (editing.value && form.mode === 'CAR' && form.fromAt && form.toAt ? [form.fromAt, form.toAt] as const : null), async (ends) => {
  const mine = ++driveSeq;
  formDrive.value = null;
  if (!ends) return;
  const [from, to] = ends.map((p) => ({ lat: p.latitude, lon: p.longitude }));
  try {
    const found = await api.drivingRoute(from, to);
    if (mine === driveSeq) formDrive.value = found;
  } catch {
    /* ohne Route bleibt das Formular, wie es ist */
  }
});
const arrivalSuggestion = computed(() => {
  const minutes = formDrive.value?.minutes;
  const at = minutes == null ? null : suggestedArrival(form.departure, minutes, form.shift);
  return at && at !== form.arrival ? at : null;
});
const suggestionText = computed(() => {
  const at = arrivalSuggestion.value;
  if (!at) return '';
  const day = at.slice(0, 10);
  return `Ankunft ${at.slice(11)}${day === form.departure.slice(0, 10) ? '' : ` am ${formatDate(day, true)}`} übernehmen`;
});

function openForm(r?: RouteDto) {
  Object.assign(form, r ? routeFormOf(r, tripCurrency.value) : emptyRouteForm(tripCurrency.value));
  formError.value = null;
  errorAt.value = null;
  editing.value = r ?? 'new';
  // Erst nach dem Watcher-Durchlauf anfragen: Der setzt beim Aufsetzen des Formulars die Treffer zurück
  // und verwirft sonst die eben gestartete Anfrage.
  if (r && isFlight.value) {
    void nextTick(() => {
      void lookup('from');
      void lookup('to');
    });
  }
}
useOpenNew(() => { if (canEdit.value) openForm(); });

function editCurrent() {
  if (current.value) openForm(current.value);
}

function replace(saved: RouteDto) {
  const i = routes.value.findIndex((r) => r.id === saved.id);
  if (i < 0) routes.value.push(saved);
  else routes.value.splice(i, 1, saved);
}

async function save() {
  formError.value = null;
  errorAt.value = null;
  const result = toRouteInput(form, tripCurrency.value, browserZone);
  const input = result.input;
  if (!input) {
    formError.value = result.error;
    errorAt.value = result.field ?? null;
    // Der Fokus holt das Feld samt Meldung ins Bild
    if (result.field) document.getElementById(`route-${result.field}`)?.focus();
    return;
  }
  saving.value = true;
  try {
    const target = editing.value;
    const saved = target === 'new'
      ? await api.addRoute(tripId, input)
      : await api.updateRoute(tripId, (target as RouteDto).id, input);
    replace(saved);
    editing.value = null;
  } catch (e) {
    formError.value = (e as Error).message;
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>
    <BookingReviews class="mt-5" :trip-id="tripId" kind="ROUTE" :can-edit="canEdit" @imported="load" />

    <div v-if="routes.length" class="card mt-5 p-5">
      <p class="num text-[1.75rem] font-bold leading-none">
        {{ routes.length }} <span class="text-[1.0625rem] font-normal text-muted">Strecken</span>
      </p>
      <p v-if="summary" class="row-sub mt-2">{{ summary }}</p>
    </div>

    <div v-else-if="!loadError" class="card mt-5 p-5">
      <p class="text-[1.0625rem] font-semibold">Noch keine Strecken erfasst</p>
      <p class="row-sub mt-1">
        Trag Anreise, Abreise und Wege unterwegs ein – Auto, Zug, Flugzeug oder Schiff. Alle Mitreisenden sehen sie.
      </p>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Strecke hinzufügen</button>
    </div>

    <template v-if="routes.length">
      <p class="section-label mt-5">Ansicht</p>
      <div class="flex flex-wrap gap-2" role="group" aria-label="Ansicht der Strecken">
        <button
          v-for="v in visibleViews"
          :key="v.value"
          type="button"
          class="chip-btn"
          :class="{ active: view === v.value }"
          :aria-pressed="view === v.value"
          @click="view = v.value"
        >{{ v.label }}</button>
      </div>

      <section v-for="d in days" :key="d.day" class="mt-5" :aria-label="`${dayKindLabel(d)}, ${dayTitle(d.day)}`">
        <h2 class="section-label !mb-2">{{ dayKindLabel(d) }} · {{ dayTitle(d.day) }}</h2>
        <div class="group">
          <button
            v-for="r in d.routes"
            :key="r.id"
            type="button"
            class="row w-full text-left"
            @click="openId = r.id"
          >
            <!-- Schiff an einem Tag nach der Abfahrt: nur wo es an diesem Tag ist – Start und Ende stehen am Abfahrtstag. -->
            <span v-if="shipOnDay(r, d.day)" class="min-w-0 flex-1">
              <span class="chip chip-accent whitespace-nowrap">{{ MODE_LABELS[r.mode] }}</span>
              <span class="mt-1 block break-words font-semibold">{{ shipDayText(r, d.day) }}</span>
              <span v-for="line in shiftLines(r)" :key="line" class="row-sub num mt-0.5 block break-words">{{ line }}</span>
            </span>
            <span v-else class="min-w-0 flex-1">
              <span class="flex flex-wrap items-center gap-x-3 gap-y-1">
                <span class="chip chip-accent whitespace-nowrap">{{ MODE_LABELS[r.mode] }}</span>
                <span class="num font-semibold">{{ wallClock(r.departureAt) }} – {{ wallClock(r.arrivalAt) }}</span>
                <span v-if="badgeOf(r)" class="chip whitespace-nowrap" :class="{ 'chip-danger': badgeOf(r)!.tone === 'danger', 'chip-reserved': badgeOf(r)!.tone === 'warn', 'chip-booked': badgeOf(r)!.tone === 'ok', 'chip-info': badgeOf(r)!.tone === 'info' }">{{ badgeOf(r)!.label }}</span>
                <span v-if="r.arrivalDay !== r.departureDay" class="row-sub num">{{ daysLater(r) > 0 ? '+' : '−' }}{{ Math.abs(daysLater(r)) }} Tag{{ Math.abs(daysLater(r)) > 1 ? 'e' : '' }}</span>
              </span>
              <!-- Am Abfahrtstag Start und Ziel, an den Folgetagen nur noch das Ziel: Der Startort spielt dann keine Rolle mehr. -->
              <span v-if="d.day === r.departureDay" class="mt-1 block break-words">{{ listPlaceLabel(r.from) }}</span>
              <span class="block break-words" :class="{ 'mt-1': d.day !== r.departureDay }"><span aria-hidden="true">→ </span>{{ listPlaceLabel(r.to) }}</span>
              <!-- Nummer, Dauer, Kosten: umbrechen statt abschneiden, sonst verschwindet der Preis hinter einer langen Zugnummer -->
              <span v-if="subline(r)" class="row-sub mt-0.5 block break-words">{{ subline(r) }}</span>
              <!-- Dieselbe Strecke steht an jedem ihrer Tage; an den Folgetagen sagt eine Zeile, dass es nicht noch eine ist. -->
              <span v-if="d.day !== r.departureDay" class="row-sub mt-0.5 block">Gleiche Strecke wie am {{ formatDate(r.departureDay, true) }}{{ d.day === r.arrivalDay ? ' – Ankunft an diesem Tag' : ' – noch unterwegs' }}</span>
              <span v-for="line in shiftLines(r)" :key="line" class="row-sub num mt-0.5 block break-words">{{ line }}</span>
            </span>
          </button>
        </div>
      </section>

      <p v-if="returnHint && view !== 'ARRIVAL'" class="row-sub mt-3 px-4">{{ returnHint }}</p>

      <p v-if="!days.length" class="row-sub mt-5 px-4">
        Für diese Ansicht ist keine Strecke erfasst – die Ansicht „Alle“ zeigt alle Tage.
      </p>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Strecke hinzufügen</button>
    </template>

    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>

    <Sheet v-if="current" :title="`${MODE_LABELS[current.mode]} am ${formatDate(current.departureDay, true)}`" view @close="openId = null">
      <p class="mt-1 text-[1.0625rem] font-semibold break-words">{{ legLabel(current) }}</p>
      <!-- Transfer vom Ankunftsort zur nächsten Unterkunft (#212): Schätzung, ohne Preise -->
      <section v-if="departureOrigin(current)" class="mt-4" aria-label="Transfer zum Abfahrtsort">
        <p class="section-label">{{ transferTitle(current, departureOrigin(current)!.name, true) }}</p>
        <TransferOptions
          :from-lat="departureOrigin(current)!.lat"
          :from-lon="departureOrigin(current)!.lon"
          :to-lat="current.from.latitude!"
          :to-lon="current.from.longitude!"
          :to-name="placeText(current.from)"
          :at="current.departureAt.slice(0, 16)"
          arrive-by
          :flight="current.mode === 'FLIGHT'"
        />
      </section>
      <p v-else-if="!home && current.id === firstFlightId" class="row-sub mt-4">
        Für den Weg von zu Hause: Adresse unter Mehr → Meine Adresse eintragen.
      </p>
      <section v-if="transferTarget(current)" class="mt-4" aria-label="Transfer vom Ankunftsort">
        <p class="section-label">{{ transferTitle(current, transferTarget(current)!.name, false) }}</p>
        <TransferOptions
          :from-lat="transferTarget(current)!.from.lat!"
          :from-lon="transferTarget(current)!.from.lon!"
          :to-lat="transferTarget(current)!.to.lat"
          :to-lon="transferTarget(current)!.to.lon"
          :to-name="transferTarget(current)!.name"
          :at="current.arrivalAt.slice(0, 16)"
          :flight="current.mode === 'FLIGHT'"
        />
      </section>
      <p v-if="spansZones(current)" class="row-sub mt-1">
        Zeiten in der Ortszeit am jeweiligen Ort. Abfahrt und Ankunft liegen in verschiedenen Zeitzonen.
      </p>
      <dl class="mt-4 grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-[0.9375rem]">
        <dt class="text-muted">Von</dt>
        <dd>{{ placeText(current.from) }}</dd>
        <dt class="text-muted">Nach</dt>
        <dd>{{ placeText(current.to) }}</dd>
        <dt class="text-muted">Abfahrt</dt>
        <dd class="num">{{ timeText(current.departureAt, current) }}</dd>
        <dt class="text-muted">Ankunft</dt>
        <dd class="num">{{ arrivalText(current) }}</dd>
        <dt class="text-muted">Dauer</dt>
        <dd class="num">{{ durationLabel(current) }}</dd>
        <template v-if="driving.get(current.id)">
          <dt class="text-muted">Strecke</dt>
          <dd class="num">
            {{ kmText(driving.get(current.id)!.meters) }}<template v-if="driving.get(current.id)!.source === 'LINE'"> Luftlinie
              <span class="row-sub block">Straßenroute gerade nicht verfügbar.</span>
            </template>
          </dd>
          <template v-if="driving.get(current.id)!.minutes != null">
            <dt class="text-muted">Fahrzeit</dt>
            <dd class="num">
              ca. {{ minutesText(driving.get(current.id)!.minutes!) }}
              <span class="row-sub block">Ohne Verkehr und Pausen.<template v-if="longerThanPlanned(current, driving.get(current.id)!)"> Länger als deine geplante Dauer.</template></span>
              <span class="row-sub block">Route: {{ driving.get(current.id)!.source === 'OSRM' ? 'OSRM' : 'Valhalla (FOSSGIS)' }}, © OpenStreetMap-Mitwirkende</span>
            </dd>
          </template>
        </template>
        <template v-if="current.number">
          <dt class="text-muted">Nummer</dt>
          <dd>{{ current.number }}</dd>
        </template>
        <template v-if="statusOf(current)">
          <dt class="text-muted">Flugstatus</dt>
          <dd>
            <span v-if="badgeOf(current)" class="font-semibold">{{ badgeOf(current)!.label }}</span>
            <span v-else>Noch keine Angaben des Anbieters</span>
            <span v-for="line in shiftLines(current)" :key="line" class="num block">{{ line }}</span>
            <span v-if="statusOf(current)!.departureGate || statusOf(current)!.departureTerminal" class="block">
              Abflug {{ [statusOf(current)!.departureTerminal && `Terminal ${statusOf(current)!.departureTerminal}`, statusOf(current)!.departureGate && `Gate ${statusOf(current)!.departureGate}`].filter(Boolean).join(' · ') }}
            </span>
            <span v-if="statusOf(current)!.arrivalTerminal" class="block">Ankunft Terminal {{ statusOf(current)!.arrivalTerminal }}</span>
            <span class="row-sub block">Stand {{ new Date(statusOf(current)!.checkedAt).toLocaleString('de-DE', { dateStyle: 'short', timeStyle: 'short' }) }}</span>
          </dd>
        </template>
        <template v-if="current.carKind">
          <dt class="text-muted">Auto</dt>
          <dd>{{ current.carKind === 'RENTAL' ? 'Mietwagen' : 'Eigenes Auto' }}</dd>
        </template>
        <template v-if="current.bookingReference">
          <dt class="text-muted">Buchung</dt>
          <dd>{{ current.bookingReference }}</dd>
        </template>
        <template v-if="current.seat">
          <dt class="text-muted">Sitz</dt>
          <dd>{{ current.seat }}</dd>
        </template>
        <template v-if="current.luggage">
          <dt class="text-muted">Gepäck</dt>
          <dd>{{ current.luggage }}</dd>
        </template>
        <template v-if="current.cost">
          <dt class="text-muted">Kosten</dt>
          <dd class="num">{{ costText(current.cost) }}</dd>
        </template>
        <template v-if="current.notes">
          <dt class="text-muted">Notizen</dt>
          <dd>{{ current.notes }}</dd>
        </template>
      </dl>
      <p v-if="unresolved(current.from) || unresolved(current.to)" class="row-sub mt-3">
        Mindestens ein Flughafencode steht nicht im Verzeichnis – Name und Stadt wurden frei eingetragen.
      </p>
      <a
        v-if="current.link"
        :href="current.link"
        target="_blank"
        rel="noopener noreferrer"
        class="btn btn-tinted btn-block mt-4"
      >Zur Buchung öffnen <span aria-hidden="true">↗</span></a>

      <template v-if="canEdit">
        <div class="mt-5 grid gap-2">
          <button type="button" class="btn btn-tinted btn-block" @click="editCurrent">Bearbeiten</button>
          <button type="button" class="btn btn-danger btn-block" @click="deleting = current">Löschen</button>
        </div>
      </template>
      <p v-else class="row-sub mt-4">OWNER und EDITOR ändern Strecken – du siehst sie nur.</p>
    </Sheet>

    <Sheet v-if="editing" :title="editing === 'new' ? 'Strecke hinzufügen' : 'Strecke bearbeiten'" @close="editing = null">
      <form class="mt-2 grid gap-3" novalidate @submit.prevent="save">
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Art</span>
          <select v-model="form.mode" class="field">
            <option v-for="m in TRAVEL_MODES" :key="m" :value="m">{{ MODE_LABELS[m] }}</option>
          </select>
        </label>

        <fieldset v-if="form.mode === 'CAR'" class="grid gap-2">
          <legend class="mb-1 text-[0.8125rem] font-medium">Mietwagen oder eigenes Auto?</legend>
          <div class="grid grid-cols-2 gap-2">
            <button type="button" class="btn" :class="form.carKind === 'RENTAL' ? 'btn-primary' : 'btn-tinted'" :aria-pressed="form.carKind === 'RENTAL'" @click="form.carKind = 'RENTAL'">Mietwagen</button>
            <button type="button" class="btn" :class="form.carKind === 'OWN' ? 'btn-primary' : 'btn-tinted'" :aria-pressed="form.carKind === 'OWN'" @click="form.carKind = 'OWN'">Eigenes Auto</button>
          </div>
        </fieldset>

        <template v-for="end in ENDS" :key="end">
          <!-- Auto: mit Adressvorschlägen, denn Strecke und Fahrzeit brauchen Koordinaten. Freitext geht weiter. -->
          <div v-if="form.mode === 'CAR'">
            <label :for="`route-${end}`" class="mb-1 block text-[0.8125rem] font-medium">{{ end === 'from' ? 'Von' : 'Nach' }}</label>
            <AddressSearch
              :input-id="`route-${end}`" :model-value="form[`${end}Name`]" placeholder="Adresse oder Ort" :invalid="errorAt === end"
              @update:model-value="typedPlace(end, $event)" @pick="pickedPlace(end, $event)"
            />
          </div>
          <label v-else class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">
              {{ end === 'from' ? 'Von' : 'Nach' }}{{ isFlight ? ' – Flughafencode' : '' }}
            </span>
            <input
              v-if="isFlight"
              :id="`route-${end}`"
              v-model="form[`${end}Code`]"
              :aria-invalid="errorAt === end || undefined"
              :aria-describedby="errorAt === end ? `route-${end}-error` : undefined"
              class="field uppercase"
              maxlength="3"
              placeholder="z. B. HAM"
              autocomplete="off"
              autocapitalize="characters"
              spellcheck="false"
              @blur="lookup(end)"
            />
            <input
              v-else
              :id="`route-${end}`"
              :value="form[`${end}Name`]"
              :aria-invalid="errorAt === end || undefined"
              :aria-describedby="errorAt === end ? `route-${end}-error` : undefined"
              class="field"
              placeholder="Adresse, Bahnhof oder Hafen"
              autocomplete="off"
              @input="typedPlace(end, ($event.target as HTMLInputElement).value)"
            />
          </label>
          <p v-if="errorAt === end" :id="`route-${end}-error`" role="alert" class="error-text !mx-0 !mt-1">{{ formError }}</p>
          <template v-if="isFlight">
            <p v-if="airportOf(end)" class="row-sub -mt-1">
              {{ airportOf(end)!.name }}<template v-if="airportOf(end)!.city">, {{ airportOf(end)!.city }}</template>
            </p>
            <label v-else-if="found[end] === 'unknown'" class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Name zu diesem Code (optional)</span>
              <input v-model="form[`${end}Name`]" class="field" placeholder="z. B. Flughafen des kleinen Orts" autocomplete="off" />
              <span class="row-sub mt-1 block">
                Code nicht im Verzeichnis – trag Name und Stadt ein, wie sie auf der Buchung stehen.
              </span>
            </label>
          </template>
          <label v-if="(!isFlight && !(form.mode === 'CAR' && form[`${end}At`])) || found[end] === 'unknown'" class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Stadt (optional)</span>
            <input v-model="form[`${end}City`]" class="field" placeholder="z. B. Hamburg" autocomplete="off" />
          </label>
        </template>
        <p v-if="lookupNote" class="row-sub">{{ lookupNote }}</p>

        <p class="section-label !mb-0 mt-1">Zeiten</p>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Abfahrt – Ortszeit am Start</span>
          <input v-model="form.departure" class="field" type="datetime-local" />
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Ankunft – Ortszeit am Ziel</span>
          <input v-model="form.arrival" class="field" type="datetime-local" />
        </label>
        <div v-if="formDrive" aria-live="polite">
          <p v-if="formDrive.minutes != null" class="row-sub num">{{ kmText(formDrive.meters) }}, ca. {{ minutesText(formDrive.minutes) }} ohne Verkehr und Pausen</p>
          <p v-else class="row-sub num">{{ kmText(formDrive.meters) }} Luftlinie. Straßenroute gerade nicht verfügbar.</p>
          <button v-if="arrivalSuggestion" type="button" class="btn btn-tinted btn-block mt-2" @click="form.arrival = arrivalSuggestion">{{ suggestionText }}</button>
        </div>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Nummer</span>
          <input v-model="form.number" class="field" placeholder="z. B. LH 1234, ICE 601" autocomplete="off" />
        </label>

        <button
          type="button" class="btn-plain justify-self-start -ml-2" :aria-expanded="showExtras"
          aria-controls="route-extras" @click="moreOpen = !moreOpen"
        >{{ showExtras ? 'Weitere Angaben ausblenden' : 'Weitere Angaben (Zeitzone, Buchung, Kosten …)' }}</button>
        <div id="route-extras" v-if="showExtras" class="grid gap-3">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Zeitversatz des Ziels</span>
            <select v-model.number="form.shift" class="field">
              <option v-for="s in SHIFTS" :key="s" :value="s">{{ shiftLabel(s) }}</option>
            </select>
            <span class="row-sub mt-1 block">Anders als bei dir zu Hause, etwa −6 h von Hamburg nach New York.</span>
          </label>
          <div class="grid grid-cols-2 gap-2">
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Buchungsreferenz</span>
              <input v-model="form.bookingReference" class="field" placeholder="z. B. X7KQ2P" autocomplete="off" />
            </label>
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Sitz</span>
              <input v-model="form.seat" class="field" placeholder="z. B. 12A" autocomplete="off" />
            </label>
          </div>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Gepäck</span>
            <input v-model="form.luggage" class="field" placeholder="z. B. 1 Koffer, 1 Handgepäck" autocomplete="off" />
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Link zur Buchung</span>
            <input v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
          </label>

          <p class="section-label !mb-0 mt-1">Kosten</p>
          <div class="grid grid-cols-[1fr_auto] items-end gap-2">
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Betrag</span>
              <input v-model="form.amount" class="field" inputmode="decimal" placeholder="189,99" autocomplete="off" />
            </label>
            <label class="block">
              <span class="mb-1 block text-[0.8125rem] font-medium">Währung</span>
              <select v-model="form.currency" class="field">
                <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
              </select>
            </label>
          </div>
          <div v-if="isForeign" class="block">
            <label for="route-rate" class="mb-1 block text-[0.8125rem] font-medium">Kurs: 1 {{ form.currency }} in {{ tripCurrency }}</label>
            <input id="route-rate" v-model="form.exchangeRate" class="field" inputmode="decimal" placeholder="z. B. 0,92" autocomplete="off" />
            <RateSuggestion :from="form.currency" :to="tripCurrency" @apply="form.exchangeRate = $event" />
          </div>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Notizen</span>
            <textarea v-model="form.notes" class="field" rows="2" placeholder="z. B. Online-Check-in ab 24 h vorher"></textarea>
          </label>
        </div>

        <p v-if="formError && !errorAt" role="alert" class="error-text !mx-0">{{ formError }}</p>
        <button class="btn btn-primary btn-block" type="submit" :disabled="saving">
          {{ editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern' }}
        </button>
      </form>
    </Sheet>

    <ConfirmSheet
      v-if="deleting"
      title="Strecke löschen?"
      :message="`„${legLabel(deleting)}“ wird für alle Mitreisenden entfernt.`"
      confirm-label="Löschen"
      :pending="deleteAct.pending.value"
      :error="deleteAct.error.value"
      @confirm="doDelete"
      @close="deleting = null"
    />
  </div>
</template>
