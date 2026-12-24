<script setup lang="ts">
// Strecken einer Reise (#21): Anreise, Abreise und Wege unterwegs, gruppiert nach Abfahrtstag.
// Alle Teilnehmer lesen; OWNER und EDITOR legen Strecken an, ändern und löschen sie.
// Zeiten sind die Ortszeiten am jeweiligen Ort; der Tagesplan führt jede Strecke an ihrem Abfahrts- und Ankunftstag.
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useOpenNew } from '../lib/useOpenNew';
import { useRoute } from 'vue-router';
import { api, type AccommodationOptionDto, type AirportDto, type DrivingRouteDto, type FlightStatusDto, type RouteCostDto, type RouteDto, type RoutePlaceDto, type TravelMode } from '../api/client';
import { cruiseDay, shipDayLabel } from '../lib/dayPlace';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { formatDate, formatMoney, joinPlace, parseIsoDate, shortPlace, todayIso } from '../lib/format';
import type { AddressHit } from '../lib/lodgings';
import { distanceM } from '../lib/tripMap';
import { loadHomeAddress, MAX_TRANSFER_M, staysOn, transferDestination } from '../lib/homeAddress';
import TransferOptions from '../components/TransferOptions.vue';
import AddressSearch from '../components/AddressSearch.vue';
import { kmText, longerThanPlanned, minutesText, suggestedArrival } from '../lib/driving';
import { useDriving } from '../lib/useDriving';
import {
  MODE_LABELS, ROUTE_VIEWS, SHIFTS, TRAVEL_MODES, browserZone, costLabel, dayKindLabel, durationLabel,
  emptyRouteForm, inView, routeErrors, legLabel, listPlaceLabel, offsetMinutes, planDays, placeLabel, missingReturnHint, flightBadge, shiftedTime, statusByRoute, routeFormOf, shiftLabel, toRouteInput, wallClock,
  wallDate, type RouteForm, type RouteView,
} from '../lib/routes';
import { useAction } from '../lib/useAction';
import { useFormErrors } from '../lib/useFormErrors';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { useTripDetailStore } from '../stores/tripDetail';
import RateSuggestion from '../components/RateSuggestion.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PlusIcon from '../components/PlusIcon.vue';
import RowChevron from '../components/RowChevron.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import Sheet from '../components/Sheet.vue';
import DateField from '../components/DateField.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import MoreFields from '../components/MoreFields.vue';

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
// Am Computer wählt „Ansicht“ in der linken Spalte. Am Handy stehen bis zu drei Strecken untereinander, ab der vierten teilen
// sie sich auf Reiter auf: So passt die Seite auf den Bildschirm.
const wide = useWide();
const view = ref<RouteView>('ALL');
const phase = ref<RouteView | null>(null);
const allDays = computed(() => planDays(routes.value, detail.trip?.endDate));
const phaseTabs = computed(() => {
  if (wide.value || routes.value.length < 4) return [];
  const tabs = ROUTE_VIEWS.filter((v) => v.value !== 'ALL' && allDays.value.some((d) => inView(d, v.value))).map((v) => ({ id: v.value, label: v.label }));
  return tabs.length > 1 ? tabs : [];
});
/** Gewählter Reiter; ohne Wahl der erste mit einem Tag, der noch kommt. */
const activePhase = computed({
  get: () => {
    const has = (id: RouteView, from = '') => allDays.value.some((d) => inView(d, id) && d.day >= from);
    const picked = phaseTabs.value.find((t) => t.id === phase.value) ?? phaseTabs.value.find((t) => has(t.id, todayIso())) ?? phaseTabs.value[0];
    return picked?.id ?? 'ALL';
  },
  set: (v) => { phase.value = v; },
});
const days = computed(() => allDays.value.filter((d) => inView(d, wide.value ? view.value : activePhase.value)));
const total = computed(() => Math.round(routes.value.reduce((s, r) => s + (r.cost?.amountInTripCurrency ?? 0), 0) * 100) / 100);
const hasCosts = computed(() => routes.value.some((r) => r.cost));

const summary = computed(() => {
  const parts: string[] = [];
  if (hasCosts.value) parts.push(`Kosten ${formatMoney(total.value, tripCurrency.value)}`);
  const all = allDays.value;
  if (all.length > 1 && all[all.length - 1].isDeparture) parts.push(`Anreise ${formatDate(all[0].day, true)} · Abreise ${formatDate(all[all.length - 1].day, true)}`);
  else if (all.length > 1) parts.push(`Anreise ${formatDate(all[0].day, true)}`);
  else if (all.length === 1) parts.push(`${dayKindLabel(all[0])} am ${formatDate(all[0].day, true)}`);
  return parts.join(' · ');
});

// „Abreise“ nur anbieten, wenn es eine gibt (sonst führt der Chip ins Leere).
const visibleViews = computed(() => ROUTE_VIEWS.filter((v) => v.value !== 'DEPARTURE' || allDays.value.some((d) => d.isDeparture)));

watch(visibleViews, (list) => { if (!list.some((v) => v.value === view.value)) view.value = 'ALL'; });

const returnHint = computed(() => missingReturnHint(allDays.value, detail.trip?.endDate, (d) => formatDate(d, true)));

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
const saving = ref(false);
const form = reactive<RouteForm>(emptyRouteForm('EUR'));
const errors = useFormErrors('route', () => routeErrors(form, tripCurrency.value, browserZone));
const isFlight = computed(() => form.mode === 'FLIGHT');
const currencies = computed(() => {
  const own = tripCurrency.value.toUpperCase();
  return [own, ...COMMON_CURRENCIES.filter((c) => c !== own)];
});
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
// In Reiserwährung ist das Kursfeld weg – ein alter Kurs darin würde das Speichern verhindern
watch(isForeign, (foreign) => { if (!foreign) form.exchangeRate = ''; });
/** Beim Bearbeiten sind die weiteren Angaben offen, wenn schon etwas ausgefüllt ist. */
const hasExtras = computed(() => !!(form.carKind || form.shift || form.number.trim() || form.bookingReference.trim() || form.seat.trim()
  || form.luggage.trim() || form.link.trim() || form.amount.trim() || form.exchangeRate.trim() || form.notes.trim()
  || form.currency !== tripCurrency.value));
const EXTRAS: Record<TravelMode, string> = {
  CAR: 'Mietwagen, Kosten, Buchungsnummer, Notizen',
  TRAIN: 'Zugnummer, Sitz, Kosten, Notizen',
  FLIGHT: 'Flugnummer, Zeitzone, Kosten, Notizen',
  FERRY: 'Buchungsnummer, Kosten, Notizen',
  OTHER: 'Buchungsnummer, Kosten, Notizen',
};
const CAR_KINDS = [{ value: 'RENTAL', label: 'Mietwagen' }, { value: 'OWN', label: 'Eigenes Auto' }] as const;
const NUMBER_LABELS: Partial<Record<TravelMode, string>> = { FLIGHT: 'Flugnummer', TRAIN: 'Zugnummer' };

/** „Womit?“: zuerst die drei häufigsten, der Rest hinter „Mehr …“. */
const MAIN_MODES: readonly TravelMode[] = ['CAR', 'TRAIN', 'FLIGHT'];
const allModes = ref(false);
const modes = computed(() => (allModes.value || !MAIN_MODES.includes(form.mode) ? TRAVEL_MODES : MAIN_MODES));
async function showAllModes() {
  allModes.value = true;
  await nextTick();
  document.getElementById('route-mode-FERRY')?.focus();
}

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

/** Von Hand geändert: Stadt und Koordinaten des alten Orts passen nicht mehr. */
function typedPlace(end: End, name: string) {
  form[`${end}Name`] = name;
  form[`${end}City`] = '';
  form[`${end}At`] = null;
}
function pickedPlace(end: End, hit: AddressHit) {
  form[`${end}Name`] = hit.address;
  form[`${end}City`] = shortPlace(hit.place);
  form[`${end}At`] = { latitude: hit.latitude, longitude: hit.longitude };
}

/** Tag oder Uhrzeit einer Ortszeit („2027-06-14T09:30“) als eigenes Feld. */
function timePart(key: 'departure' | 'arrival', index: 0 | 1) {
  return computed({
    get: () => form[key].split('T')[index] ?? '',
    set: (value: string) => {
      const [day = '', time = ''] = form[key].split('T');
      const next = index === 0 ? [value, time] : [day, value];
      form[key] = next.some(Boolean) ? next.join('T') : '';
    },
  });
}
const departureDate = timePart('departure', 0);
const departureTime = timePart('departure', 1);
const arrivalDate = timePart('arrival', 0);
const arrivalTime = timePart('arrival', 1);

/** Autofahrt: Die Ankunft folgt der berechneten Fahrzeit, bis jemand sie selbst einträgt. */
const arrivalByHand = ref(false);
function setDepartureDate(day: string) {
  const before = departureDate.value;
  departureDate.value = day;
  // Meist kommt man am selben Tag an
  if ((form.mode !== 'CAR' || arrivalByHand.value) && (!arrivalDate.value || arrivalDate.value === before)) arrivalDate.value = day;
}
function setArrivalDate(day: string) {
  arrivalDate.value = day;
  arrivalByHand.value = true;
}
function setArrivalTime(time: string) {
  arrivalTime.value = time;
  if (time && !arrivalDate.value) arrivalDate.value = departureDate.value;
  arrivalByHand.value = true;
}

// Autofahrt mit bekannten Orten: Strecke, Fahrzeit und daraus die Ankunft (#78).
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
const calculatedArrival = computed(() => {
  const minutes = formDrive.value?.minutes;
  return minutes == null ? null : suggestedArrival(form.departure, minutes, form.shift);
});
watch([calculatedArrival, () => form.mode], ([at, mode]) => {
  if (arrivalByHand.value) return;
  // Ohne Berechnung bleibt der Tag der Abfahrt als Vorschlag stehen
  form.arrival = at ?? (mode !== 'CAR' && departureDate.value ? `${departureDate.value}T` : '');
});
function useCalculated() {
  arrivalByHand.value = false;
  form.arrival = calculatedArrival.value ?? '';
}
/** „14:45“, an einem anderen Tag als die Abfahrt „01:45 am 26. Feb.“ */
function arrivalClock(at: string): string {
  const [day, time] = at.split('T');
  return day === departureDate.value ? time : `${time} am ${formatDate(day)}`;
}
const arrivalValue = computed(() => {
  if (!arrivalDate.value || !arrivalTime.value) return 'noch offen';
  return `${arrivalClock(form.arrival)}${arrivalByHand.value ? '' : ', berechnet'}`;
});
const arrivalNote = computed(() => {
  const d = formDrive.value;
  if (d?.minutes != null) return `${kmText(d.meters)}, ca. ${minutesText(d.minutes)} ohne Verkehr und Pausen`;
  if (d) return `${kmText(d.meters)} Luftlinie. Die Fahrzeit ist gerade nicht verfügbar.`;
  return form.arrival || (form.fromAt && form.toAt) ? undefined : 'Wird berechnet, wenn du Start und Ziel aus den Vorschlägen wählst.';
});

function openForm(r?: RouteDto) {
  Object.assign(form, r ? routeFormOf(r, tripCurrency.value) : emptyRouteForm(tripCurrency.value));
  arrivalByHand.value = !!r;
  allModes.value = false;
  formError.value = null;
  errors.reset();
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
  // Zum Reiter der Strecke wechseln, sonst wäre eine neue Strecke nach dem Sichern nicht zu sehen
  const day = allDays.value.find((d) => d.day === saved.departureDay);
  phase.value = phaseTabs.value.find((t) => day && inView(day, t.id))?.id ?? null;
}

async function save() {
  formError.value = null;
  if (!(await errors.validate())) return;
  const { input } = toRouteInput(form, tripCurrency.value, browserZone);
  if (!input) return;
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
    <Teleport v-if="!wide && canEdit && routes.length" defer to="#trip-head-actions">
      <button type="button" class="btn-round" aria-label="Strecke hinzufügen" @click="openForm()"><PlusIcon /></button>
    </Teleport>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div v-if="!routes.length && !loadError" class="card mt-3 p-5 lg:mt-5 lg:max-w-2xl">
      <p class="text-[1.0625rem] font-semibold">Noch keine Strecken erfasst</p>
      <p class="row-sub mt-1">
        Trag Anreise, Abreise und Wege unterwegs ein – Auto, Zug, Flugzeug oder Schiff. Alle Mitreisenden sehen sie.
        <template v-if="canEdit">Eine Buchungsbestätigung lädst du in der Übersicht über „+“ hoch.</template>
      </p>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Strecke hinzufügen</button>
    </div>

    <SegmentedTabs v-if="phaseTabs.length" v-model="activePhase" class="mt-2" :tabs="phaseTabs" label="Strecken" prefix="route" />
    <!-- Am Computer: links Überblick und Ansicht, rechts die Tage -->
    <div v-if="routes.length" class="cols-side">
      <div v-if="wide">
        <div class="card mt-5 p-5">
          <p class="num text-[1.75rem] font-bold leading-none">
            {{ routes.length }} <span class="text-[1.0625rem] font-normal text-muted">Strecken</span>
          </p>
          <p v-if="summary" class="row-sub mt-2">{{ summary }}</p>
        </div>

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
      </div>

      <div :id="phaseTabs.length ? 'route-panel' : undefined" :role="phaseTabs.length ? 'tabpanel' : undefined" :aria-labelledby="phaseTabs.length ? `route-tab-${activePhase}` : undefined">
        <section v-for="d in days" :key="d.day" class="lg:mt-5" :aria-label="`${dayKindLabel(d)}, ${dayTitle(d.day)}`">
          <h2 class="section-label lg:!mb-2">{{ phaseTabs.length ? '' : `${dayKindLabel(d)} · ` }}{{ dayTitle(d.day) }}</h2>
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
                <span class="mt-1 block break-words">
                  <template v-if="d.day === r.departureDay"><span class="lg:block">{{ listPlaceLabel(r.from) }}</span>{{ ' ' }}</template>
                  <span class="lg:block"><span aria-hidden="true">→ </span>{{ listPlaceLabel(r.to) }}</span>
                </span>
                <!-- Nummer, Dauer, Kosten: umbrechen statt abschneiden, sonst verschwindet der Preis hinter einer langen Zugnummer -->
                <span v-if="subline(r)" class="row-sub mt-0.5 block break-words">{{ subline(r) }}</span>
                <!-- Dieselbe Strecke steht an jedem ihrer Tage; an den Folgetagen sagt eine Zeile, dass es nicht noch eine ist. -->
                <span v-if="d.day !== r.departureDay" class="row-sub mt-0.5 block">Gleiche Strecke wie am {{ formatDate(r.departureDay, true) }}{{ d.day === r.arrivalDay ? ' – Ankunft an diesem Tag' : ' – noch unterwegs' }}</span>
                <span v-for="line in shiftLines(r)" :key="line" class="row-sub num mt-0.5 block break-words">{{ line }}</span>
              </span>
              <RowChevron />
            </button>
          </div>
        </section>

        <p v-if="returnHint && (!wide || view !== 'ARRIVAL')" class="row-sub mt-3 px-4">{{ returnHint }}</p>

        <p v-if="!days.length" class="row-sub mt-5 px-4">
          Für diese Ansicht ist keine Strecke erfasst – die Ansicht „Alle“ zeigt alle Tage.
        </p>
        <p v-if="!wide && (hasCosts || phaseTabs.length)" class="row-sub num mt-3 px-4">
          {{ routes.length === 1 ? '1 Strecke' : `${routes.length} Strecken` }} insgesamt<template v-if="hasCosts">, {{ formatMoney(total, tripCurrency) }}</template>
        </p>
      </div>

      <button v-if="wide && canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Strecke hinzufügen</button>
    </div>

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

    <Sheet v-if="editing" form :title="editing === 'new' ? 'Neue Strecke' : 'Strecke bearbeiten'" @close="editing = null">
      <FormBody :submit-label="editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern'" :errors="errors" :error="formError" :pending="saving" @submit="save">
        <FormField group name="mode" label="Womit?">
          <div class="grid gap-2" :class="modes === MAIN_MODES ? 'grid-cols-4' : 'grid-cols-3'">
            <button
              v-for="m in modes" :id="`route-mode-${m}`" :key="m" type="button" class="pick-btn"
              :aria-pressed="form.mode === m" @click="form.mode = m"
            >{{ MODE_LABELS[m] }}</button>
            <button v-if="modes === MAIN_MODES" type="button" class="pick-btn" aria-label="Mehr … Verkehrsmittel" @click="showAllModes">Mehr …</button>
          </div>
        </FormField>

        <template v-for="end in ENDS" :key="end">
          <FormField v-if="isFlight" v-slot="{ attrs }" :name="end" :label="`${end === 'from' ? 'Von' : 'Nach'} – Flughafencode`">
            <input
              v-bind="attrs" v-model="form[`${end}Code`]" class="field uppercase placeholder:normal-case" maxlength="3" placeholder="z. B. HAM"
              autocomplete="off" autocapitalize="characters" spellcheck="false" @blur="lookup(end)"
            />
            <p v-if="airportOf(end)" class="row-sub mt-1.5">
              {{ airportOf(end)!.name }}<template v-if="airportOf(end)!.city">, {{ airportOf(end)!.city }}</template>
            </p>
          </FormField>
          <!-- Freitext geht immer; ein gewählter Vorschlag bringt Koordinaten für Strecke, Fahrzeit und Transfer mit. -->
          <FormField v-else v-slot="{ attrs }" :name="end" :label="end === 'from' ? 'Von' : 'Nach'">
            <AddressSearch
              v-bind="attrs" :model-value="joinPlace(form[`${end}Name`], form[`${end}City`])" :located="!!form[`${end}At`]"
              placeholder="Adresse, Bahnhof oder Hafen" @update:model-value="typedPlace(end, $event)" @pick="pickedPlace(end, $event)"
            />
          </FormField>
          <FormField
            v-if="isFlight && found[end] === 'unknown'" v-slot="{ attrs }" :name="`${end}Name`" label="Flughafen und Stadt" optional
            hint="Der Code steht nicht im Verzeichnis – trag den Ort ein, wie er auf der Buchung steht."
          >
            <input
              v-bind="attrs" :value="joinPlace(form[`${end}Name`], form[`${end}City`])" class="field" placeholder="z. B. Flugplatz Husum" autocomplete="off"
              @input="typedPlace(end, ($event.target as HTMLInputElement).value)"
            />
          </FormField>
        </template>
        <p v-if="lookupNote" class="row-sub">{{ lookupNote }}</p>

        <div class="grid grid-cols-2 items-start gap-3">
          <FormField v-slot="{ attrs }" name="departureDate" label="Abfahrt">
            <DateField
              v-bind="attrs" :model-value="departureDate" title="Abfahrt" variant="field" placeholder="Tag"
              :anchor="detail.trip?.startDate ?? undefined" @update:model-value="setDepartureDate"
            />
          </FormField>
          <FormField v-slot="{ attrs }" name="departureTime" label="Uhrzeit" full-label="Uhrzeit der Abfahrt">
            <input v-bind="attrs" v-model="departureTime" class="field num" type="time" />
          </FormField>
        </div>
        <!-- Autofahrt: Die Ankunft ergibt sich aus der Fahrzeit und klappt nur zum Ändern auf. -->
        <MoreFields title="Ankunft" :always="form.mode !== 'CAR'" :sub="arrivalNote" :value="arrivalValue">
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="arrivalDate" :label="form.mode === 'CAR' ? 'Tag' : 'Ankunft'" full-label="Ankunft">
              <DateField
                v-bind="attrs" :model-value="arrivalDate" title="Ankunft" variant="field" placeholder="Tag"
                :anchor="departureDate || detail.trip?.startDate || undefined" @update:model-value="setArrivalDate"
              />
            </FormField>
            <FormField v-slot="{ attrs }" name="arrivalTime" label="Uhrzeit" full-label="Uhrzeit der Ankunft">
              <input
                v-bind="attrs" :value="arrivalTime" class="field num" type="time"
                @input="setArrivalTime(($event.target as HTMLInputElement).value)"
              />
            </FormField>
          </div>
          <button
            v-if="arrivalByHand && calculatedArrival && calculatedArrival !== form.arrival" type="button" class="btn btn-tinted btn-block"
            @click="useCalculated"
          >Ankunft {{ arrivalClock(calculatedArrival) }} übernehmen</button>
          <p v-if="form.mode !== 'CAR'" class="row-sub -mt-1">Beide Zeiten in der Ortszeit vor Ort.</p>
        </MoreFields>

        <MoreFields :sub="EXTRAS[form.mode]" :open="editing !== 'new' && hasExtras">
          <FormField v-if="form.mode === 'CAR'" group name="carKind" label="Mietwagen oder eigenes Auto?">
            <div class="grid grid-cols-2 gap-2">
              <button
                v-for="k in CAR_KINDS" :key="k.value" type="button" class="pick-btn" :aria-pressed="form.carKind === k.value"
                @click="form.carKind = form.carKind === k.value ? '' : k.value"
              >{{ k.label }}</button>
            </div>
          </FormField>
          <FormField v-slot="{ attrs }" name="number" :label="NUMBER_LABELS[form.mode] ?? 'Nummer'">
            <input v-bind="attrs" v-model="form.number" class="field" :placeholder="isFlight ? 'z. B. LH 1234' : 'z. B. ICE 601'" autocomplete="off" />
          </FormField>
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="bookingReference" label="Buchungsnummer">
              <input v-bind="attrs" v-model="form.bookingReference" class="field" placeholder="z. B. X7KQ2P" autocomplete="off" />
            </FormField>
            <FormField v-slot="{ attrs }" name="seat" label="Sitz">
              <input v-bind="attrs" v-model="form.seat" class="field" placeholder="z. B. 12A" autocomplete="off" />
            </FormField>
          </div>
          <FormField v-slot="{ attrs }" name="luggage" label="Gepäck">
            <input v-bind="attrs" v-model="form.luggage" class="field" placeholder="z. B. 1 Koffer, 1 Handgepäck" autocomplete="off" />
          </FormField>
          <FormField v-slot="{ attrs }" name="shift" label="Zeitversatz des Ziels" hint="Anders als bei dir zu Hause, etwa −6 h von Hamburg nach New York.">
            <select v-bind="attrs" v-model.number="form.shift" class="field">
              <option v-for="s in SHIFTS" :key="s" :value="s">{{ shiftLabel(s) }}</option>
            </select>
          </FormField>
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="amount" label="Kosten">
              <input v-bind="attrs" v-model="form.amount" class="field num" inputmode="decimal" placeholder="z. B. 189,99" autocomplete="off" />
            </FormField>
            <FormField v-slot="{ attrs }" name="currency" label="Währung">
              <select v-bind="attrs" v-model="form.currency" class="field">
                <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
              </select>
            </FormField>
          </div>
          <FormField v-if="isForeign" v-slot="{ attrs }" name="exchangeRate" :label="`Kurs: 1 ${form.currency} in ${tripCurrency}`">
            <input v-bind="attrs" v-model="form.exchangeRate" class="field num" inputmode="decimal" placeholder="z. B. 0,92" autocomplete="off" />
            <RateSuggestion :from="form.currency" :to="tripCurrency" @apply="form.exchangeRate = $event" />
          </FormField>
          <FormField v-slot="{ attrs }" name="link" label="Link zur Buchung">
            <input v-bind="attrs" v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
          </FormField>
          <FormField v-slot="{ attrs }" name="notes" label="Notizen">
            <textarea v-bind="attrs" v-model="form.notes" class="field" rows="2" placeholder="z. B. Online-Check-in ab 24 h vorher"></textarea>
          </FormField>
        </MoreFields>
      </FormBody>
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
