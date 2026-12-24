<script setup lang="ts">
import DateField from '../components/DateField.vue';
import DateRangeField from '../components/DateRangeField.vue';
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import {
  api, type AccommodationOptionDto, type AccommodationOptionInput, type Board, type OptionStatus, type PriceUnit,
} from '../api/client';
import RateSuggestion from '../components/RateSuggestion.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import { currencyForCountry } from '../lib/countryCurrency';
import LodgingSearch from '../components/LodgingSearch.vue';
import AddressSearch from '../components/AddressSearch.vue';
import type { AddressHit, Lodging } from '../lib/lodgings';
import RestaurantList from '../components/RestaurantList.vue';
import ShopList from '../components/ShopList.vue';
import SightList from '../components/SightList.vue';
import BriefingCard from '../components/BriefingCard.vue';
import PlusIcon from '../components/PlusIcon.vue';
import RowChevron from '../components/RowChevron.vue';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import MoreFields from '../components/MoreFields.vue';
import InfoTip from '../components/InfoTip.vue';
import {
  BOARD_LABELS, COMMON_CURRENCIES, OPTION_STATUSES, OPTION_STATUS_LABELS, PRICE_UNIT_LABELS, checkedPrice,
  checkedStay, movedOrder, normalizeStay, parseRate, SORT_LABELS, sortOptions, stayLabel, staySegments, statusChipClass,
  type SortDir, type SortKey,
} from '../lib/accommodation';
import { formatDate, formatMoney, formatNearDate, formatRange, joinPlace, parseAmount, shortPlace, todayIso } from '../lib/format';
import { FieldProblem, caught } from '../lib/formErrors';
import { useFormErrors } from '../lib/useFormErrors';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import type { Place } from '../lib/weather';
import { addDays } from '../lib/calendar';
import { berthLabel } from '../lib/dayPlace';
import { useTripDetailStore } from '../stores/tripDetail';
import { displayCurrency, ensureRate, moneyWithDisplay } from '../lib/displayCurrency';

// Unterkunfts-Optionen (#19): sammeln, in Reiserwährung vergleichen, auswählen. Lesen dürfen alle
// Teilnehmer, ändern OWNER und EDITOR – die Bedienelemente folgen detail.canEdit.
const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const options = ref<AccommodationOptionDto[]>([]);
const loadError = ref<string | null>(null);
const act = useAction();

const tripCurrency = computed(() => detail.trip?.currency ?? options.value[0]?.tripCurrency ?? 'EUR');
const canEdit = computed(() => detail.canEdit);
/** Am Computer eine Tabelle neben dem Überblick, am Handy eine Liste. */
const wide = useWide();
// Anzeigewährung (#110): Beträge in Reisewährung, bei fremder Währung mit Gegenwert („≈ …“)
const money = (n: number | null | undefined) => (n == null ? '–' : moneyWithDisplay(n, tripCurrency.value));
watch([tripCurrency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });
const hasForeign = computed(() => options.value.some((o) => o.amount != null && o.currency !== tripCurrency.value));

async function load() {
  try {
    options.value = await api.listAccommodation(tripId);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

function replace(updated: AccommodationOptionDto) {
  const i = options.value.findIndex((o) => o.id === updated.id);
  if (i >= 0) options.value[i] = updated;
  else options.value.push(updated);
}

// --- Vergleich: sortierbar, verworfene zuletzt, günstigster Gesamtpreis markiert ---
const sortKey = ref<SortKey>('priceTotal');
const sortDir = ref<SortDir>('asc');
// „Reihenfolge“ zeigt immer die gespeicherte Folge von vorn nach hinten – eine Richtung dazu gibt es nicht.
const sorted = computed(() => sortOptions(options.value, sortKey.value, sortKey.value === 'position' ? 'asc' : sortDir.value));
const cheapest = computed<AccommodationOptionDto | null>(() => {
  const priced = sorted.value.filter((o) => o.status !== 'DISCARDED' && o.priceTotalInTripCurrency != null);
  if (priced.length < 2) return null;
  return priced.reduce((min, o) => ((o.priceTotalInTripCurrency ?? 0) < (min.priceTotalInTripCurrency ?? 0) ? o : min));
});
const subline = computed(() => {
  const favorites = options.value.filter((o) => o.status === 'FAVORITE').length;
  const parts = [
    favorites ? `${favorites} ${favorites === 1 ? 'Favorit' : 'Favoriten'}` : null,
    cheapest.value ? `günstigster Gesamtpreis ${money(cheapest.value.priceTotalInTripCurrency)}` : null,
  ];
  return parts.filter(Boolean).join(' · ') || 'Noch keine Preise erfasst';
});

// --- Stationen (#20): welche gebuchte Unterkunft gilt je Nacht – Lücken heißen „ohne Unterkunft“ ---
const segments = computed(() => {
  if (!options.value.some((o) => o.status === 'BOOKED' && !!o.stay?.checkInDate)) return [];
  return staySegments(detail.trip, options.value);
});

// --- Reihenfolge (#20): bleibt gespeichert, unabhängig davon, wie der Vergleich gerade sortiert ist ---
const movingId = ref<string | null>(null);
const moveError = ref<string | null>(null);
async function move(o: AccommodationOptionDto, direction: -1 | 1) {
  const ids = movedOrder(options.value, o.id, direction);
  if (!ids) return;
  movingId.value = o.id;
  moveError.value = null;
  try {
    await api.reorderAccommodation(tripId, ids);
    // Die neue Reihenfolge steht fest – die Liste muss dafür nicht neu geladen werden.
    const byId = new Map(options.value.map((x) => [x.id, x]));
    options.value = ids.map((id, i) => ({ ...(byId.get(id) as AccommodationOptionDto), position: i + 1 }));
  } catch (e) {
    moveError.value = (e as Error).message;
    await load(); // veraltete Ansicht: frische Reihenfolge holen
  } finally {
    movingId.value = null;
  }
}

function cancellationLabel(o: AccommodationOptionDto): string {
  if (o.freeCancellationUntil) return `kostenlos bis ${formatDate(o.freeCancellationUntil, true)}`;
  if (o.cancellationTerms) return o.cancellationTerms;
  return '–';
}

/** Zeilen unter dem Namen in der Liste am Handy: Ort und Preis je Nacht, Zeitraum, Stornofrist. */
function listLines(o: AccommodationOptionDto): string[] {
  return [
    [shortPlace(o.placeName), o.pricePerNightInTripCurrency == null ? null : `${money(o.pricePerNightInTripCurrency)} je Nacht`].filter(Boolean).join(' · '),
    o.stay?.checkInDate && o.stay.checkOutDate ? formatRange(o.stay.checkInDate, o.stay.checkOutDate) : null,
    o.freeCancellationUntil ? `kostenlos stornieren bis ${formatNearDate(o.freeCancellationUntil, todayIso())}` : o.cancellationTerms,
  ].filter((x): x is string => !!x);
}

// --- Details und Status einer Option ---
const openId = ref<string | null>(null);
const current = computed(() => options.value.find((o) => o.id === openId.value) ?? null);
const confirm = ref<{ option: AccommodationOptionDto; status: OptionStatus } | null>(null);
const confirmAct = useAction();
const deleting = ref<AccommodationOptionDto | null>(null);
const deleteAct = useAction();

const recorded = computed(() => {
  const o = current.value;
  if (!o || o.amount == null) return null;
  const rate = o.exchangeRate !== 1 && o.exchangeRate != null ? ` · Kurs 1 ${o.currency} = ${o.exchangeRate} ${o.tripCurrency}` : '';
  return `${formatMoney(o.amount, o.currency ?? undefined)} ${PRICE_UNIT_LABELS[o.priceUnit ?? 'TOTAL']}${rate}`;
});
const stayContact = computed(() => {
  const s = current.value?.stay;
  return [s?.contactName, s?.contactPhone, s?.contactEmail].filter(Boolean).join(' · ') || null;
});
const statusHint = computed(() => {
  switch (current.value?.status) {
    case 'BOOKED': return 'Zählt als Unterkunft der Reise – damit lässt sich die Reise auf „gebucht“ stellen.';
    case 'DISCARDED': return 'Bleibt zum Nachlesen stehen, steht im Vergleich aber zuletzt.';
    case 'FAVORITE': return 'Steht ganz vorne – reserviert oder gebucht ist damit noch nichts.';
    default: return 'Gesammelt zum Vergleichen.';
  }
});

function setStatus(o: AccommodationOptionDto, status: OptionStatus) {
  if (status === o.status) return;
  // Buchen und „nicht mehr gebucht“ betreffen die ganze Reise: mit Rückfrage.
  if (status === 'BOOKED' || o.status === 'BOOKED') {
    confirmAct.error.value = null;
    confirm.value = { option: o, status };
    return;
  }
  void act.run(async () => replace(await api.setAccommodationStatus(tripId, o.id, status)));
}
const confirmMessage = computed(() => {
  const c = confirm.value;
  if (!c) return '';
  return c.status === 'BOOKED'
    ? `„${c.option.name}“ gilt ab jetzt für alle Mitreisenden als gebuchte Unterkunft dieser Reise.`
    : `„${c.option.name}“ wird als nicht mehr gebucht vermerkt – etwa nach einer Stornierung. Die Reise behält ihren Status.`;
});
const confirmStatus = () => {
  const c = confirm.value;
  if (!c) return;
  void confirmAct.run(async () => {
    replace(await api.setAccommodationStatus(tripId, c.option.id, c.status));
    confirm.value = null;
  });
};
const doDelete = () => {
  const o = deleting.value;
  if (!o) return;
  void deleteAct.run(async () => {
    await api.removeAccommodation(tripId, o.id);
    options.value = options.value.filter((x) => x.id !== o.id);
    deleting.value = null;
    openId.value = null;
  });
};

// --- Formular: anlegen und ersetzen ---
interface OptionForm {
  name: string; placeName: string; latitude: number | null; longitude: number | null; link: string;
  amount: string; priceUnit: PriceUnit; nights: string; currency: string; exchangeRate: string;
  freeCancellationUntil: string; cancellationTerms: string; board: Board; notes: string;
  // Unterbringung (#20) – alles optional
  checkInDate: string; checkInTime: string; checkOutDate: string; checkOutTime: string; address: string;
  bookingReference: string; contactName: string; contactPhone: string; contactEmail: string;
  // Kreuzfahrt: Hafenplan je Tag (leerer Hafen = Seetag)
  cruise: boolean; portCalls: PortRow[];
}
interface PortRow {
  date: string; placeName: string; latitude: number | null; longitude: number | null; arrivalTime: string; departureTime: string;
}
const editing = ref<AccommodationOptionDto | 'new' | null>(null);
const formError = ref<string | null>(null);
const saving = ref(false);
const emptyForm = (): OptionForm => ({
  name: '', placeName: '', latitude: null, longitude: null, link: '', amount: '', priceUnit: 'TOTAL', nights: '',
  currency: tripCurrency.value, exchangeRate: '', freeCancellationUntil: '', cancellationTerms: '', board: 'NONE', notes: '',
  checkInDate: '', checkInTime: '', checkOutDate: '', checkOutTime: '', address: '', bookingReference: '',
  contactName: '', contactPhone: '', contactEmail: '', cruise: false, portCalls: [],
});
/** Hafenplan an den Zeitraum anpassen: je Tag von Check-in bis Check-out eine Zeile, schon Eingetragenes bleibt. */
function syncPortRows() {
  if (!form.cruise || !form.checkInDate || !form.checkOutDate || form.checkOutDate <= form.checkInDate) return;
  const byDate = new Map(form.portCalls.map((r) => [r.date, r]));
  const rows: PortRow[] = [];
  for (let d = form.checkInDate; d <= form.checkOutDate && rows.length < 120; d = addDays(d, 1)) {
    rows.push(byDate.get(d) ?? { date: d, placeName: '', latitude: null, longitude: null, arrivalTime: '', departureTime: '' });
  }
  form.portCalls = rows;
}
/** Häfen nach Entfernung sortieren: vom letzten Hafen davor aus, sonst vom Urlaubsort bzw. der Unterkunft. */
function portNear(i: number): { latitude: number; longitude: number } | null {
  const before = form.portCalls.slice(0, i).reverse().find((r) => r.latitude != null && r.longitude != null);
  if (before) return { latitude: before.latitude as number, longitude: before.longitude as number };
  return searchNear.value;
}
function onPortPick(row: PortRow, p: Place | null) {
  row.latitude = p?.latitude ?? null;
  row.longitude = p?.longitude ?? null;
}
const form = reactive<OptionForm>(emptyForm());
watch(() => [form.cruise, form.checkInDate, form.checkOutDate], syncPortRows);
/** Beim Bearbeiten sind die weiteren Angaben offen, wenn schon etwas ausgefüllt ist. */
const hasExtras = computed(() => !!(form.amount.trim() || form.link.trim() || form.exchangeRate.trim()
  || form.freeCancellationUntil || form.cancellationTerms.trim() || form.checkInTime || form.checkOutTime
  || form.bookingReference.trim() || form.contactName.trim() || form.contactPhone.trim() || form.contactEmail.trim()
  || form.notes.trim() || form.priceUnit !== 'TOTAL' || form.currency !== tripCurrency.value || form.board !== 'NONE' || form.cruise));
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
// In Reiserwährung ist das Kursfeld weg – ein alter Kurs darin würde das Speichern verhindern
watch(isForeign, (foreign) => { if (!foreign) form.exchangeRate = ''; });
const currencies = computed(() => {
  const own = tripCurrency.value.toUpperCase();
  const extra = form.currency && form.currency !== own && !COMMON_CURRENCIES.includes(form.currency) ? [form.currency] : [];
  return [own, ...COMMON_CURRENCIES.filter((c) => c !== own), ...extra];
});

function openForm(o?: AccommodationOptionDto) {
  Object.assign(form, emptyForm());
  if (o) {
    Object.assign(form, {
      name: o.name,
      placeName: o.placeName ?? '',
      latitude: o.latitude ?? null,
      longitude: o.longitude ?? null,
      link: o.link ?? '',
      amount: o.amount != null ? String(o.amount) : '',
      priceUnit: o.priceUnit ?? 'TOTAL',
      nights: o.nights != null ? String(o.nights) : '',
      currency: o.currency ?? tripCurrency.value,
      exchangeRate: o.exchangeRate != null && o.exchangeRate !== 1 ? String(o.exchangeRate) : '',
      freeCancellationUntil: o.freeCancellationUntil ?? '',
      cancellationTerms: o.cancellationTerms ?? '',
      board: o.board ?? 'NONE',
      notes: o.notes ?? '',
      checkInDate: o.stay?.checkInDate ?? '',
      checkInTime: o.stay?.checkInTime ?? '',
      checkOutDate: o.stay?.checkOutDate ?? '',
      checkOutTime: o.stay?.checkOutTime ?? '',
      address: o.stay?.address ?? '',
      bookingReference: o.stay?.bookingReference ?? '',
      contactName: o.stay?.contactName ?? '',
      contactPhone: o.stay?.contactPhone ?? '',
      contactEmail: o.stay?.contactEmail ?? '',
      cruise: (o.stay?.portCalls?.length ?? 0) > 0,
      portCalls: (o.stay?.portCalls ?? []).map((c) => ({
        date: c.date, placeName: c.placeName ?? '', latitude: c.latitude, longitude: c.longitude,
        arrivalTime: c.arrivalTime ? c.arrivalTime.slice(0, 5) : '', departureTime: c.departureTime ? c.departureTime.slice(0, 5) : '',
      })),
    } satisfies OptionForm);
  }
  formError.value = null;
  errors.reset();
  editing.value = o ?? 'new';
}
function editCurrent() {
  const o = current.value;
  if (!o) return;
  openId.value = null;
  openForm(o);
}
const searchNear = computed(() =>
  form.latitude != null && form.longitude != null ? { latitude: form.latitude, longitude: form.longitude }
    : detail.trip?.latitude != null && detail.trip?.longitude != null ? { latitude: detail.trip.latitude, longitude: detail.trip.longitude }
      : null);
/** Unterkunft gefunden (#150): Ort, Adresse und Koordinaten kommen mit. */
function onLodging(l: Lodging) {
  setPlace(l);
  // Währung aus dem Land, solange noch kein Betrag und keine eigene Währung eingetragen ist
  const cur = currencyForCountry(l.countryCode);
  if (cur && !form.amount.trim() && !form.exchangeRate.trim() && form.currency === tripCurrency.value) form.currency = cur;
}
/** Ein Feld für Ort und Adresse: Die Liste zeigt den Ort, die Details die Adresse. */
function setPlace(hit: Pick<AddressHit, 'address' | 'place' | 'latitude' | 'longitude'>) {
  form.placeName = hit.place || hit.address;
  form.address = hit.address === hit.place ? '' : hit.address;
  form.latitude = hit.latitude;
  form.longitude = hit.longitude;
}
/** Von Hand geändert: Adresse und Koordinaten des alten Orts passen nicht mehr. */
function typedPlace(text: string) {
  form.placeName = text;
  form.address = '';
  form.latitude = null;
  form.longitude = null;
}
// Nächte aus dem Aufenthalt (Check-in bis Check-out); null, solange einer fehlt oder die Reihenfolge nicht stimmt
const stayNights = computed(() => {
  if (!form.checkInDate || !form.checkOutDate) return null;
  const n = Math.round((Date.parse(`${form.checkOutDate}T12:00:00Z`) - Date.parse(`${form.checkInDate}T12:00:00Z`)) / 86_400_000);
  return n > 0 ? n : null;
});
watch(stayNights, (n) => { if (n != null) form.nights = String(n); });
function toInput(): AccommodationOptionInput {
  const text = (v: string) => (v.trim() ? v.trim() : null);
  const nights = form.nights.trim() ? Number(form.nights) : null;
  if (nights != null && !Number.isInteger(nights)) throw new FieldProblem('nights', 'Die Anzahl der Nächte muss eine ganze Zahl sein.');
  const base: AccommodationOptionInput = {
    name: form.name.trim(),
    placeName: text(form.placeName),
    latitude: form.latitude,
    longitude: form.longitude,
    link: text(form.link),
    nights,
    freeCancellationUntil: form.freeCancellationUntil || null,
    cancellationTerms: text(form.cancellationTerms),
    board: form.board,
    notes: text(form.notes),
    stay: normalizeStay({
      checkInDate: form.checkInDate || null,
      checkInTime: form.checkInTime || null,
      checkOutDate: form.checkOutDate || null,
      checkOutTime: form.checkOutTime || null,
      address: text(form.address),
      bookingReference: text(form.bookingReference),
      contactName: text(form.contactName),
      contactPhone: text(form.contactPhone),
      contactEmail: text(form.contactEmail),
      portCalls: form.cruise && form.checkInDate && form.checkOutDate
        ? form.portCalls
          .filter((r) => r.date >= form.checkInDate && r.date <= form.checkOutDate)
          .map((r) => ({
            date: r.date, placeName: text(r.placeName), latitude: r.latitude, longitude: r.longitude,
            arrivalTime: r.arrivalTime || null, departureTime: r.departureTime || null,
          }))
        : [],
    }),
  };
  if (!form.amount.trim()) return base;
  const amount = parseAmount(form.amount);
  if (amount == null) throw new FieldProblem('amount', 'Preis als Betrag mit höchstens zwei Nachkommastellen eingeben, z. B. „1.250,00“.');
  const rate = form.exchangeRate.trim() ? parseRate(form.exchangeRate) : null;
  if (form.exchangeRate.trim() && rate == null) throw new FieldProblem('exchangeRate', 'Kurs als Zahl eingeben, z. B. „0,085“.');
  return {
    ...base,
    amount,
    priceUnit: form.priceUnit,
    // Kurs nur bei Fremdwährung mitschicken: in Reiserwährung gilt immer 1
    currency: isForeign.value ? form.currency.trim().toUpperCase() : undefined,
    exchangeRate: isForeign.value ? (rate ?? undefined) : undefined,
  };
}

/** Das Formular als Request, geprüft mit denselben Regeln und Meldungen wie im Backend. */
function checkedInput(): AccommodationOptionInput {
  const input = toInput();
  checkedPrice({ ...input, exchangeRate: input.exchangeRate ?? null }, tripCurrency.value);
  const editingOption = editing.value && editing.value !== 'new' ? editing.value : null;
  checkedStay(input.stay, {
    trip: detail.trip,
    booked: editingOption?.status === 'BOOKED',
    bookedOthers: options.value.filter((o) => o.status === 'BOOKED' && o.id !== editingOption?.id),
  });
  return input;
}
const errors = useFormErrors('option', () => (form.name.trim()
  ? caught(checkedInput)
  : [{ field: 'name', message: 'Gib der Unterkunft einen Namen.', missing: true }]));

async function save() {
  formError.value = null;
  if (!(await errors.validate())) return;
  saving.value = true;
  try {
    const input = checkedInput();
    const target = editing.value;
    const saved = target === 'new'
      ? await api.addAccommodation(tripId, input)
      : await api.updateAccommodation(tripId, (target as AccommodationOptionDto).id, input);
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
    <Teleport v-if="!wide && canEdit && options.length" defer to="#trip-head-actions">
      <button type="button" class="btn-round" aria-label="Option hinzufügen" @click="openForm()"><PlusIcon /></button>
    </Teleport>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div v-if="!options.length && !loadError" class="card mt-3 p-5 lg:mt-5 lg:max-w-2xl">
      <p class="text-[1.0625rem] font-semibold">Noch keine Unterkünfte im Blick</p>
      <p class="row-sub mt-1">
        Sammle ein paar Angebote an einem Ort und vergleiche Preise und Stornierfristen. Alle Mitreisenden sehen sie.
        <template v-if="canEdit">Eine Buchungsbestätigung lädst du in der Übersicht über „+“ hoch.</template>
      </p>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Option hinzufügen</button>
    </div>

    <!-- Am Computer: links Überblick und Stationen, rechts der Vergleich -->
    <div v-if="options.length" class="cols-side">
      <div>
        <div v-if="wide" class="card mt-5 p-5">
          <p class="num text-[1.75rem] font-bold leading-none">
            {{ options.length }} <span class="text-[1.0625rem] font-normal text-muted">{{ options.length === 1 ? 'Option' : 'Optionen' }} im Vergleich</span>
          </p>
          <p class="row-sub mt-2">{{ subline }}</p>
        </div>

        <template v-if="segments.length">
          <p class="section-label flex flex-wrap items-center gap-x-1.5 lg:mt-5">Stationen<InfoTip v-if="!wide" term="accommodationStations" /></p>
          <p v-if="wide" class="row-sub">Welche gebuchte Unterkunft gilt je Nacht – und wo noch eine fehlt.</p>
          <ul :class="wide ? 'mt-3 grid gap-2' : 'group'">
            <li v-for="(s, i) in segments" :key="i" :class="wide ? 'card flex items-baseline justify-between gap-3 !p-4' : 'row justify-between'">
              <div class="min-w-0">
                <p class="lg:font-semibold" :class="s.option ? '' : 'text-muted'">
                  {{ s.option?.name ?? 'Ohne Unterkunft – unterwegs oder noch offen' }}
                </p>
                <p class="row-sub">{{ formatRange(s.from, s.to) }}</p>
              </div>
              <span class="num shrink-0 text-muted max-lg:text-[0.9375rem]">{{ s.nights }} {{ s.nights === 1 ? 'Nacht' : 'Nächte' }}</span>
            </li>
          </ul>
          <p v-if="wide && detail.trip?.endDate" class="row-sub mt-2">Rückreise am {{ formatDate(detail.trip.endDate, true) }}.</p>
        </template>
      </div>

      <!-- Am Handy: Liste mit Sortierung in der Zeile darüber -->
      <div v-if="!wide">
        <div class="section-label !mb-0 !mt-2 flex flex-wrap items-center gap-x-1.5">
          <span>{{ options.length }} {{ options.length === 1 ? 'Option' : 'Optionen' }}</span>
          <InfoTip term="accommodationCompare" />
          <span class="ml-auto flex items-center normal-case tracking-normal">
            <select v-model="sortKey" aria-label="Sortieren nach" class="min-h-[44px] bg-transparent text-right text-[0.9375rem] font-semibold text-accent outline-none">
              <option v-for="(label, key) in SORT_LABELS" :key="key" :value="key">{{ label }}</option>
            </select>
            <button
              v-if="sortKey !== 'position'" type="button" class="-mr-3 flex h-[44px] w-[44px] items-center justify-center text-accent"
              :aria-label="sortDir === 'asc' ? 'Aufsteigend sortiert, Reihenfolge umdrehen' : 'Absteigend sortiert, Reihenfolge umdrehen'"
              @click="sortDir = sortDir === 'asc' ? 'desc' : 'asc'"
            >
              <svg aria-hidden="true" viewBox="0 0 12 12" class="h-3.5 w-3.5 fill-current" :class="sortDir === 'asc' ? '' : 'rotate-180'"><path d="M6 1.2 10.2 6H7.6v4.8H4.4V6H1.8Z" /></svg>
            </button>
          </span>
        </div>
        <ul class="group" aria-label="Unterkunfts-Optionen im Vergleich">
          <li v-for="(o, index) in sorted" :key="o.id">
            <button type="button" class="row w-full text-left active:bg-fill" :class="{ 'text-muted': o.status === 'DISCARDED' }" @click="openId = o.id">
              <span class="min-w-0 flex-1">
                <span class="flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span class="line-clamp-3 break-words font-semibold">{{ o.name }}</span>
                  <span class="chip whitespace-nowrap" :class="statusChipClass(o.status)">{{ OPTION_STATUS_LABELS[o.status] }}</span>
                </span>
                <span v-for="line in listLines(o)" :key="line" class="row-sub block break-words">{{ line }}</span>
              </span>
              <span class="num shrink-0 text-right">
                <span class="block font-semibold">{{ money(o.priceTotalInTripCurrency) }}</span>
                <span v-if="o.amount != null && (o.currency ?? o.tripCurrency) !== tripCurrency" class="row-sub block">erfasst {{ formatMoney(o.priceTotal ?? o.amount, o.currency ?? 'EUR') }}</span>
                <span v-if="cheapest && o.id === cheapest.id" class="row-sub block">günstigster</span>
              </span>
              <RowChevron />
            </button>
            <div v-if="canEdit && sortKey === 'position'" class="flex gap-2 px-4 pb-3">
              <button
                type="button" class="btn btn-tinted flex-1 gap-1.5 !px-3" :disabled="movingId != null || index === 0"
                :aria-label="`Höher: ${o.name} in der Reihenfolge nach vorn schieben`" @click="move(o, -1)"
              ><span aria-hidden="true">↑</span> Höher</button>
              <button
                type="button" class="btn btn-tinted flex-1 gap-1.5 !px-3" :disabled="movingId != null || index === sorted.length - 1"
                :aria-label="`Tiefer: ${o.name} in der Reihenfolge nach hinten schieben`" @click="move(o, 1)"
              ><span aria-hidden="true">↓</span> Tiefer</button>
            </div>
          </li>
        </ul>
        <p v-if="moveError" class="error-text mt-3">{{ moveError }}</p>
      </div>

      <div v-else>
        <p class="section-label mt-5">Vergleich</p>
        <p class="row-sub">
          Alle Preise in {{ tripCurrency }}<template v-if="hasForeign">, Fremdwährungen mit dem erfassten Kurs umgerechnet</template>.
          Verworfene stehen zuletzt. „Reihenfolge“ zeigt die gespeicherte Folge der Unterkünfte.
        </p>
        <div class="mt-3 flex items-center gap-2">
          <label class="flex min-h-[44px] min-w-0 flex-1 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
            <span class="min-w-0 truncate text-muted lg:max-xl:hidden">Sortiert nach</span>
            <select v-model="sortKey" aria-label="Sortieren nach" class="shrink-0 bg-transparent text-accent outline-none">
              <option v-for="(label, key) in SORT_LABELS" :key="key" :value="key">{{ label }}</option>
            </select>
          </label>
          <button
            v-if="sortKey !== 'position'"
            type="button"
            class="btn btn-tinted shrink-0 whitespace-nowrap !px-3"
            :aria-label="sortDir === 'asc' ? 'Auf: aufsteigend sortiert – Reihenfolge umdrehen' : 'Ab: absteigend sortiert – Reihenfolge umdrehen'"
            @click="sortDir = sortDir === 'asc' ? 'desc' : 'asc'"
          >
            <svg aria-hidden="true" viewBox="0 0 12 12" class="mr-1 h-3 w-3 shrink-0 fill-current" :class="sortDir === 'asc' ? '' : 'rotate-180'">
              <path d="M6 1.2 10.2 6H7.6v4.8H4.4V6H1.8Z" />
            </svg>
            <span>{{ sortDir === 'asc' ? 'Aufsteigend' : 'Absteigend' }}</span>
          </button>
        </div>

        <div v-if="sorted.length" class="card mt-3">
          <!-- Auf sehr schmalen Screens scrollt die Tabelle in der Karte, statt rechts abgeschnitten zu werden.
               Der Rahmen ist fokussierbar (Tastatur: Pfeiltasten scrollen) und trägt einen Namen. -->
          <div class="cmp-scroll" tabindex="0" role="region" aria-label="Vergleichstabelle">
          <table class="cmp">
            <caption class="sr-only">Unterkunfts-Optionen im Vergleich, Preise in {{ tripCurrency }}</caption>
            <thead>
              <tr>
                <th scope="col">Unterkunft</th>
                <th scope="col" class="text-right">Je Nacht</th>
                <th scope="col" class="text-right">Gesamt</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(o, index) in sorted" :key="o.id" :class="o.status === 'DISCARDED' ? 'text-muted' : ''">
                <td>
                  <button type="button" class="hit-44 text-left font-semibold text-accent" :aria-label="`${o.name} anzeigen`" @click="openId = o.id"><span class="line-clamp-3 break-words">{{ o.name }}</span></button>
                  <p v-if="o.placeName" class="row-sub">{{ o.placeName }}</p>
                  <!-- Uhrzeiten auf eigener Zeile: in der schmalen Spalte hängt sonst ein „·“ am Zeilenende -->
                  <p v-if="stayLabel(o.stay)" class="row-sub whitespace-pre-line">{{ stayLabel(o.stay, '\n') }}</p>
                  <p class="mt-1 flex flex-wrap gap-1">
                    <span class="chip whitespace-nowrap" :class="statusChipClass(o.status)">{{ OPTION_STATUS_LABELS[o.status] }}</span>
                  </p>
                  <p v-if="o.freeCancellationUntil || o.cancellationTerms" class="row-sub mt-1">{{ cancellationLabel(o) }}</p>
                  <!-- umbruchsfähig: sonst drücken die beiden Schaltflächen die Preisspalte aus der Karte -->
                  <div v-if="canEdit && sortKey === 'position'" class="mt-2 flex flex-wrap gap-2">
                    <button
                      type="button"
                      class="btn btn-tinted !px-3"
                      :disabled="movingId != null || index === 0"
                      :aria-label="`Höher: ${o.name} in der Reihenfolge nach vorn schieben`"
                      @click="move(o, -1)"
                    ><span aria-hidden="true">↑</span> Höher</button>
                    <button
                      type="button"
                      class="btn btn-tinted !px-3"
                      :disabled="movingId != null || index === sorted.length - 1"
                      :aria-label="`Tiefer: ${o.name} in der Reihenfolge nach hinten schieben`"
                      @click="move(o, 1)"
                    ><span aria-hidden="true">↓</span> Tiefer</button>
                  </div>
                </td>
                <td class="num whitespace-nowrap text-right">{{ money(o.pricePerNightInTripCurrency) }}</td>
                <td class="num text-right">
                  {{ money(o.priceTotalInTripCurrency) }}
                  <p v-if="o.amount != null && (o.currency ?? o.tripCurrency) !== tripCurrency" class="row-sub">
                    erfasst {{ formatMoney(o.priceTotal ?? o.amount, o.currency ?? 'EUR') }}
                  </p>
                  <p v-if="cheapest && o.id === cheapest.id" class="mt-1">
                    <span class="chip chip-accent whitespace-nowrap">günstigster</span>
                  </p>
                </td>
              </tr>
            </tbody>
          </table>
          </div>
        </div>
        <p v-if="moveError" class="error-text mt-3">{{ moveError }}</p>
      </div>

      <button v-if="wide && canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Option hinzufügen</button>
    </div>

    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>

    <Sheet v-if="current" :title="current.name" view @close="openId = null">
      <p v-if="current.placeName" class="mt-1 text-muted">{{ current.placeName }}</p>
      <dl class="mt-4 grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-[0.9375rem]">
        <template v-if="current.stay && stayLabel(current.stay)">
          <dt class="text-muted">Zeitraum</dt>
          <dd>{{ stayLabel(current.stay) }}</dd>
        </template>
        <dt class="text-muted">Je Nacht</dt>
        <dd class="num">{{ money(current.pricePerNightInTripCurrency) }}</dd>
        <dt class="text-muted">Gesamt</dt>
        <dd class="num">
          {{ money(current.priceTotalInTripCurrency) }}
          <span v-if="current.nights" class="text-muted">· {{ current.nights }} Nächte</span>
        </dd>
        <template v-if="recorded">
          <dt class="text-muted">Erfasst</dt>
          <dd class="num">{{ recorded }}</dd>
        </template>
        <dt class="text-muted">Stornierung</dt>
        <dd>{{ cancellationLabel(current) }}</dd>
        <dt class="text-muted">Verpflegung</dt>
        <dd>{{ BOARD_LABELS[current.board ?? 'NONE'] }}</dd>
        <template v-if="current.stay?.address">
          <dt class="text-muted">Adresse</dt>
          <dd>{{ current.stay.address }}</dd>
        </template>
        <template v-if="current.stay?.bookingReference">
          <dt class="text-muted">Buchungsnummer</dt>
          <dd>{{ current.stay.bookingReference }}</dd>
        </template>
        <template v-if="stayContact">
          <dt class="text-muted">Kontakt</dt>
          <dd>{{ stayContact }}</dd>
        </template>
        <template v-if="current.notes">
          <dt class="text-muted">Notizen</dt>
          <dd>{{ current.notes }}</dd>
        </template>
      </dl>
      <!-- Kreuzfahrt: Hafenplan; Ideen und Restaurants je Hafen stehen bei den Aktivitäten am jeweiligen Tag -->
      <template v-if="current.stay?.portCalls?.length">
        <p class="section-label mt-5">Hafenplan</p>
        <ul class="group">
          <li v-for="c in current.stay.portCalls" :key="c.date" class="row gap-3">
            <span class="num w-24 shrink-0 text-muted">{{ formatDate(c.date, true) }}</span>
            <span class="min-w-0 flex-1">{{ c.placeName ?? 'Seetag' }}</span>
            <span v-if="berthLabel(c)" class="num shrink-0 text-muted">{{ berthLabel(c) }}</span>
          </li>
        </ul>
        <p class="row-sub mt-2">Ideen und Restaurants je Hafen findest du bei den Aktivitäten am jeweiligen Tag.</p>
      </template>
      <a
        v-if="current.link"
        :href="current.link"
        target="_blank"
        rel="noopener noreferrer"
        class="btn btn-tinted btn-block mt-4"
      >Zum Angebot öffnen <span aria-hidden="true">↗</span></a>

      <!-- Status und Bearbeiten vor den Listen der Umgebung, sonst stehen sie ganz unten im langen Blatt -->
      <template v-if="canEdit">
        <p class="section-label mt-5 mb-3 flex flex-wrap items-center gap-x-1.5">Status<InfoTip term="accommodationStatus" /></p>
        <div class="grid grid-cols-2 gap-2" role="group" aria-label="Status der Option">
          <button
            v-for="s in OPTION_STATUSES"
            :key="s"
            type="button"
            class="btn btn-block"
            :class="s === current.status ? 'btn-primary' : 'btn-tinted'"
            :aria-pressed="s === current.status"
            @click="setStatus(current, s)"
          >{{ OPTION_STATUS_LABELS[s] }}</button>
        </div>
        <p class="row-sub mt-2">{{ statusHint }}</p>
        <div class="mt-5 grid gap-2">
          <button type="button" class="btn btn-tinted btn-block" @click="editCurrent">Bearbeiten</button>
          <button v-if="current.status !== 'BOOKED'" type="button" class="btn btn-danger btn-block" @click="deleting = current">Löschen</button>
          <p v-else class="row-sub">
            Gebucht und damit Teil der Reise. Zum Löschen zuerst den Status ändern, etwa auf „verworfen“ nach einer Stornierung.
          </p>
        </div>
      </template>
      <p v-else class="row-sub mt-4">OWNER und EDITOR ändern Optionen – du siehst sie nur.</p>

      <!-- Restaurants in der Nähe (#24): geht nur mit Koordinaten, die Liste holt das Backend bei OpenStreetMap -->
      <RestaurantList
        v-if="current.latitude != null && current.longitude != null && !current.stay?.portCalls?.length"
        :trip-id="tripId"
        :lat="current.latitude"
        :lon="current.longitude"
        :start="detail.trip?.startDate"
        :end="detail.trip?.endDate"
        :currency="detail.trip?.currency ?? 'EUR'"
      />
      <!-- Supermärkte und Läden in der Nähe (#219): gleiche Bedingung wie die Restaurants -->
      <ShopList
        v-if="current.latitude != null && current.longitude != null && !current.stay?.portCalls?.length"
        :lat="current.latitude"
        :lon="current.longitude"
      />
      <!-- Landesinfos (#118): Strom, Notruf, Trinkgeld und Wikivoyage-Hinweise für das Land der Unterkunft -->
      <BriefingCard
        v-if="current.latitude != null && current.longitude != null && !current.stay?.portCalls?.length"
        :key="`${current.latitude}:${current.longitude}`"
        :lat="current.latitude"
        :lon="current.longitude"
      />
      <!-- Unternehmungen in der Nähe (#109): Museen, Parks, Aussichtspunkte … ebenfalls aus OpenStreetMap -->
      <SightList
        v-if="current.latitude != null && current.longitude != null && !current.stay?.portCalls?.length"
        :trip-id="tripId"
        :lat="current.latitude"
        :lon="current.longitude"
        :start="detail.trip?.startDate"
        :end="detail.trip?.endDate"
        :currency="detail.trip?.currency ?? 'EUR'"
      />

    </Sheet>

    <Sheet v-if="editing" form :title="editing === 'new' ? 'Neue Unterkunft' : 'Unterkunft bearbeiten'" @close="editing = null">
      <FormBody :submit-label="editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern'" :errors="errors" :error="formError" :pending="saving" @submit="save">
        <p v-if="editing !== 'new' && editing.status === 'BOOKED'" class="row-sub">Diese Unterkunft ist gebucht – Änderungen sehen alle Mitreisenden.</p>
        <FormField v-slot="{ attrs }" name="name" label="Name">
          <LodgingSearch v-bind="attrs" v-model="form.name" :autofocus="editing === 'new'" :near="searchNear" @pick="onLodging" />
        </FormField>
        <FormField v-slot="{ attrs }" name="place" label="Ort" optional>
          <AddressSearch
            v-bind="attrs" :model-value="joinPlace(form.address, form.placeName)" :near="searchNear" :located="form.latitude != null"
            placeholder="Adresse oder Stadt" @update:model-value="typedPlace" @pick="setPlace"
          />
        </FormField>
        <FormField
          v-slot="{ attrs }" name="stay" label="Aufenthalt" optional
          :hint="stayNights != null ? `${stayNights} ${stayNights === 1 ? 'Nacht' : 'Nächte'}` : undefined"
        >
          <DateRangeField v-bind="attrs" v-model:start="form.checkInDate" v-model:end="form.checkOutDate" title="Aufenthalt" variant="field" min-one-night />
        </FormField>

        <MoreFields sub="Preis, Stornierung, Verpflegung, Kontakt, Notizen" :open="editing !== 'new' && hasExtras">
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="amount" label="Preis">
              <input v-bind="attrs" v-model="form.amount" class="field num" inputmode="decimal" placeholder="z. B. 1.250,00" autocomplete="off" />
            </FormField>
            <FormField v-slot="{ attrs }" name="currency" label="Währung">
              <select v-bind="attrs" v-model="form.currency" class="field">
                <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
              </select>
            </FormField>
          </div>
          <div v-if="form.amount.trim()" class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="priceUnit" label="Preis gilt" tip="accommodationPriceUnit">
              <select v-bind="attrs" v-model="form.priceUnit" class="field">
                <option value="TOTAL">gesamt</option>
                <option value="PER_NIGHT">je Nacht</option>
              </select>
            </FormField>
            <FormField v-if="stayNights == null" v-slot="{ attrs }" name="nights" label="Nächte">
              <input v-bind="attrs" v-model="form.nights" class="field num" inputmode="numeric" placeholder="offen" autocomplete="off" />
            </FormField>
          </div>
          <FormField v-if="isForeign" v-slot="{ attrs }" name="exchangeRate" :label="`Kurs: 1 ${form.currency} in ${tripCurrency}`" tip="accommodationRate">
            <input v-bind="attrs" v-model="form.exchangeRate" class="field num" inputmode="decimal" placeholder="z. B. 0,085" autocomplete="off" />
            <RateSuggestion :from="form.currency" :to="tripCurrency" @apply="form.exchangeRate = $event" />
          </FormField>
          <FormField v-slot="{ attrs }" name="freeCancellationUntil" label="Kostenlos stornierbar bis">
            <DateField v-bind="attrs" v-model="form.freeCancellationUntil" title="Kostenlos stornierbar bis" variant="field" clearable />
          </FormField>
          <FormField v-slot="{ attrs }" name="cancellationTerms" label="Stornierbedingungen">
            <textarea v-bind="attrs" v-model="form.cancellationTerms" class="field" rows="2" placeholder="z. B. 20 % Anzahlung, nicht erstattbar"></textarea>
          </FormField>
          <FormField v-slot="{ attrs }" name="board" label="Verpflegung">
            <select v-bind="attrs" v-model="form.board" class="field">
              <option v-for="(label, value) in BOARD_LABELS" :key="value" :value="value">{{ label }}</option>
            </select>
          </FormField>
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="checkInTime" label="Check-in ab">
              <input v-bind="attrs" v-model="form.checkInTime" class="field num" type="time" />
            </FormField>
            <FormField v-slot="{ attrs }" name="checkOutTime" label="Check-out bis">
              <input v-bind="attrs" v-model="form.checkOutTime" class="field num" type="time" />
            </FormField>
          </div>
          <FormField v-slot="{ attrs }" name="bookingReference" label="Buchungsnummer">
            <input v-bind="attrs" v-model="form.bookingReference" class="field" placeholder="z. B. AB-4711" autocomplete="off" />
          </FormField>
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="contactName" label="Ansprechpartner">
              <input v-bind="attrs" v-model="form.contactName" class="field" autocomplete="off" />
            </FormField>
            <FormField v-slot="{ attrs }" name="contactPhone" label="Telefon">
              <input v-bind="attrs" v-model="form.contactPhone" class="field" type="tel" autocomplete="off" />
            </FormField>
          </div>
          <FormField v-slot="{ attrs }" name="contactEmail" label="E-Mail der Unterkunft">
            <input v-bind="attrs" v-model="form.contactEmail" class="field" type="email" autocomplete="off" />
          </FormField>
          <FormField v-slot="{ attrs }" name="link" label="Link zum Angebot">
            <input v-bind="attrs" v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
          </FormField>
          <!-- Kreuzfahrt: das Schiff ist die Unterkunft, der Hafenplan sagt, wo es an welchem Tag liegt -->
          <label class="flex min-h-[44px] items-center gap-3">
            <input v-model="form.cruise" type="checkbox" class="h-5 w-5" />
            <span class="flex-1">Kreuzfahrtschiff mit Hafenplan</span>
          </label>
          <div v-if="form.cruise" class="grid gap-2">
            <p v-if="!form.checkInDate || !form.checkOutDate" class="row-sub">Trag zuerst den Aufenthalt ein (Einschiffung bis Ausschiffung), dann erscheint je Tag eine Zeile.</p>
            <template v-else>
              <p class="row-sub">Je Tag der Hafen, in dem das Schiff liegt. Ohne Hafen ist es ein Seetag. Wetter, Ideen und Restaurants richten sich danach.</p>
              <div v-for="(row, i) in form.portCalls" :key="row.date" class="card grid grid-cols-1 gap-3 p-3">
                <FormField
                  v-slot="{ attrs }" :name="`port-${row.date}`" :label="`${formatDate(row.date, true)}${row.placeName.trim() ? '' : ' · Seetag'}`"
                  :full-label="`Hafen am ${formatDate(row.date, true)}`"
                >
                  <PlaceSearch
                    v-bind="attrs" v-model="row.placeName" kind="port" label="Hafen" located-title="Hafen gefunden" :located="row.latitude != null"
                    :near="portNear(i)" @pick="onPortPick(row, $event)"
                  />
                </FormField>
                <div v-if="row.placeName.trim()" class="grid grid-cols-2 items-start gap-3">
                  <FormField v-slot="{ attrs }" :name="`port-${row.date}-arrival`" label="Ankunft">
                    <input v-bind="attrs" v-model="row.arrivalTime" class="field num" type="time" />
                  </FormField>
                  <FormField v-slot="{ attrs }" :name="`port-${row.date}-departure`" label="Abfahrt">
                    <input v-bind="attrs" v-model="row.departureTime" class="field num" type="time" />
                  </FormField>
                </div>
              </div>
            </template>
          </div>
          <FormField v-slot="{ attrs }" name="notes" label="Notizen">
            <textarea v-bind="attrs" v-model="form.notes" class="field" rows="2" placeholder="z. B. Meerblick, 10 Minuten zum Strand"></textarea>
          </FormField>
        </MoreFields>
      </FormBody>
    </Sheet>

    <ConfirmSheet
      v-if="confirm"
      :title="confirm.status === 'BOOKED' ? 'Unterkunft buchen?' : 'Buchung aufheben?'"
      :variant="confirm.status === 'BOOKED' ? 'primary' : 'danger'"
      :message="confirmMessage"
      :confirm-label="OPTION_STATUS_LABELS[confirm.status]"
      :pending="confirmAct.pending.value"
      :error="confirmAct.error.value"
      @confirm="confirmStatus"
      @close="confirm = null; confirmAct.error.value = null"
    />
    <ConfirmSheet
      v-if="deleting"
      title="Option löschen?"
      :message="`„${deleting.name}“ wird für alle Mitreisenden entfernt.`"
      confirm-label="Löschen"
      :pending="deleteAct.pending.value"
      :error="deleteAct.error.value"
      @confirm="doDelete"
      @close="deleting = null"
    />
  </div>
</template>
