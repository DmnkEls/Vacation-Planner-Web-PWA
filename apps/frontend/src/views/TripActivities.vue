<script setup lang="ts">
import { anchorsOn } from '../lib/dayAnchors';
import { berthLabel, cruiseDay } from '../lib/dayPlace';
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { api, type AccommodationOptionDto, type ActivityDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { WEEKDAYS_SHORT, toIso } from '../lib/calendar';
import { parseIsoDate } from '../lib/format';
import { titleWithTranslation } from '../lib/placeNames';
import {
  ACTIVITY_CATEGORIES,
  BOOKING_STATUS_LABELS,
  BOOKING_STATUSES,
  CATEGORY_LABELS,
  activitiesOn,
  checkedActivity,
  costLabel,
  describeActivity,
  initialDay,
  movedOrder,
  outsidePeriod,
  timeLabel,
  tripDays,
  type ActivityForm,
} from '../lib/activities';
import type { AddressHit } from '../lib/lodgings';
import type { ActivityHit } from '../lib/activitySearch';
import RateSuggestion from '../components/RateSuggestion.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import ActivitySearch from '../components/ActivitySearch.vue';
import AddressSearch from '../components/AddressSearch.vue';
import Sheet from '../components/Sheet.vue';
import SightList from '../components/SightList.vue';
import RestaurantList from '../components/RestaurantList.vue';
import BookingReviews from '../components/BookingReviews.vue';

// Aktivitäten je Reisetag (#23): der Tagesplan eines Reisetags. Einträge mit Uhrzeit stehen nach der Uhrzeit,
// Ideen ohne Uhrzeit darunter und lassen sich dort umsortieren. Lesen dürfen alle Mitreisenden, ändern nur
// OWNER und EDITOR – deren Bedienelemente erscheinen deshalb nur, wenn `canEdit` gesetzt ist.
const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const items = ref<ActivityDto[]>([]);
const loadError = ref<string | null>(null);
const act = useAction();
const today = toIso(new Date());
/** Vom Nutzer gewählter Tag; alles andere (neue Aktivität auf einem anderen Tag) stellt ihn nicht um.
 *  `?date=JJJJ-MM-TT` öffnet den Plan direkt auf diesem Tag – so führt z. B. ein übernommenes Restaurant hierher. */
const chosen = ref<string | null>(typeof route.query.date === 'string' ? route.query.date : null);

const canEdit = computed(() => detail.canEdit);
const tripCurrency = computed(() => detail.trip?.currency ?? items.value[0]?.tripCurrency ?? 'EUR');
const days = computed(() => tripDays(detail.trip?.startDate, detail.trip?.endDate));
// Ideen rund um die Unterkunft des gewählten Tages (#109). Erst auf Tipp, weil das Backend dafür OpenStreetMap fragt.
const showNearby = ref(false);
const stays = ref<AccommodationOptionDto[]>([]);
const hasPeriod = computed(() => days.value.length > 0);
const day = computed(() => {
  if (chosen.value && days.value.includes(chosen.value)) return chosen.value;
  return initialDay(days.value, items.value, today);
});
const todays = computed(() => activitiesOn(items.value, day.value ?? ''));
const anchor = computed(() => anchorsOn(stays.value, day.value)[0] ?? null);
/** Kreuzfahrt an diesem Tag: Hafen mit Liegezeit oder Seetag. */
const cruise = computed(() => (day.value ? cruiseDay(stays.value, day.value) : null));
const berth = computed(() => (cruise.value?.kind === 'port' ? berthLabel(cruise.value.call) : null));
const ideas = computed(() => todays.value.filter((a) => a.startTime == null));
/**
 * Einträge, deren Tag nicht mehr im Reisezeitraum liegt (Review zu PR #49, Punkt 3): Der Zeitraum der Reise kann
 * sich später ändern, gespeichert bleibt alles. Sie stehen nicht in der Tagesleiste und in keinem Tagesplan –
 * deshalb zeigt sie die Übersicht gesondert, damit sie nicht unsichtbar liegen bleiben.
 */
const outside = computed(() => outsidePeriod(items.value, days.value));
const plannedPerDay = computed(() => {
  const count = new Map<string, number>();
  for (const a of items.value) {
    if (days.value.includes(a.date)) count.set(a.date, (count.get(a.date) ?? 0) + 1);
  }
  return count;
});
const plannedDays = computed(() => plannedPerDay.value.size);
const heading = computed(() => (day.value ? `Tagesplan – ${dayLabel(day.value, true)}` : 'Tagesplan'));

function dayLabel(iso: string, withYear = false): string {
  const d = parseIsoDate(iso);
  const date = d.toLocaleDateString('de-DE', { day: 'numeric', month: 'short', ...(withYear ? { year: 'numeric' } : {}) });
  return `${WEEKDAYS_SHORT[(d.getDay() + 6) % 7]}, ${date}`;
}
function ideaIndex(a: ActivityDto): number {
  return ideas.value.findIndex((x) => x.id === a.id);
}

async function load() {
  try {
    items.value = await api.listActivities(tripId);
    stays.value = await api.listAccommodation(tripId).catch(() => stays.value);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

/** Nach jeder Änderung neu laden: das Backend kennt die Tagesplan-Reihenfolge, auch bei geänderter Uhrzeit. */
async function reload(): Promise<void> {
  items.value = await api.listActivities(tripId);
  muted.value = new Set(await api.mutedActivities(tripId));
}

/** Ausflug-Erinnerungen (am Vortag): abgeschaltete Aktivitäten, und die Erinnerung der gerade bearbeiteten Aktivität. */
const muted = ref<Set<string>>(new Set());
/** Ausflug mit Uhrzeit: nur dann gibt es den Schalter. Standard ist an; abgeschaltet wird nur bei Bedarf. */
const isExcursionWithTime = computed(() => form.category === 'EXCURSION' && form.time.trim() !== '');
/** Bei einem neuen Ausflug: der Wunsch, der nach dem Anlegen gilt. */
const newRemind = ref(true);
const remindOn = computed(() => {
  const e = editing.value;
  if (e === 'new' || e === null) return newRemind.value;
  return !muted.value.has(e.id);
});
/** Schalter umlegen: bei bestehenden Ausflügen sofort gespeichert, bei neuen erst mit „Hinzufügen“. */
async function toggleReminder() {
  const e = editing.value;
  const on = !remindOn.value;
  if (e === 'new' || e === null) {
    newRemind.value = on;
    return;
  }
  try {
    await api.setActivityReminder(tripId, e.id, on);
    const next = new Set(muted.value);
    if (on) next.delete(e.id); else next.add(e.id);
    muted.value = next;
  } catch (err) {
    formError.value = (err as Error).message;
  }
}

const dayPickerOpen = ref(false);
const dayIndex = computed(() => (day.value ? days.value.indexOf(day.value) : -1));
function pickDay(d: string) {
  chosen.value = d;
  dayPickerOpen.value = false;
}
/** Ein Tag vor oder zurück, ohne seitwärts zu scrollen. */
function stepDay(delta: number) {
  const i = dayIndex.value + delta;
  if (i >= 0 && i < days.value.length) chosen.value = days.value[i];
}

async function move(a: ActivityDto, delta: -1 | 1) {
  await act.run(async () => {
    const ids = movedOrder(todays.value, a.id, delta);
    if (!ids) return;
    await api.orderActivities(tripId, a.date, ids);
    await reload();
  });
}

const editing = ref<ActivityDto | 'new' | null>(null);
const saving = ref(false);
const formError = ref<string | null>(null);
const emptyForm = (): ActivityForm => ({
  date: day.value ?? '',
  time: '',
  title: '',
  category: 'OTHER',
  placeName: '',
  latitude: null,
  longitude: null,
  amount: '',
  currency: tripCurrency.value,
  rate: '',
  bookingStatus: 'OPEN',
  link: '',
  notes: '',
});
const form = reactive<ActivityForm>(emptyForm());
/** Beim Anlegen zuerst nur das Wichtigste; „Weitere Angaben“ klappt auf. Beim Bearbeiten öffnet sich, was schon ausgefüllt ist. */
const moreOpen = ref(false);
const hasExtras = computed(() => !!(form.amount.trim() || form.link.trim() || form.rate.trim()
  || form.notes.trim() || form.bookingStatus !== 'OPEN' || form.currency !== tripCurrency.value));
const showExtras = computed(() => moreOpen.value || (editing.value !== 'new' && hasExtras.value));
watch(editing, () => { moreOpen.value = false; });
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
const currencies = computed(() => {
  const own = tripCurrency.value.toUpperCase();
  return [own, ...COMMON_CURRENCIES.filter((c) => c !== own)];
});

function openForm(a?: ActivityDto) {
  Object.assign(form, emptyForm());
  if (a) {
    Object.assign(form, {
      date: a.date,
      time: timeLabel(a.startTime),
      title: a.title,
      category: a.category,
      placeName: a.placeName ?? '',
      latitude: a.latitude ?? null,
      longitude: a.longitude ?? null,
      amount: a.amount != null ? String(a.amount) : '',
      currency: a.currency ?? tripCurrency.value,
      rate: a.exchangeRate != null && a.exchangeRate !== 1 ? String(a.exchangeRate) : '',
      bookingStatus: a.bookingStatus,
      link: a.link ?? '',
      notes: a.notes ?? '',
    } satisfies ActivityForm);
  }
  formError.value = null;
  newRemind.value = true;
  editing.value = a ?? 'new';
}
// Suche nach dem Ort: nahe am Eintrag, sonst am Reiseziel
const searchNear = computed(() =>
  form.latitude != null && form.longitude != null ? { latitude: form.latitude, longitude: form.longitude }
    : detail.trip?.latitude != null && detail.trip?.longitude != null ? { latitude: detail.trip.latitude, longitude: detail.trip.longitude }
      : null);
// Ein Vorschlag füllt Titel (schon durch das Feld gesetzt), Kategorie, Adresse und Koordinaten.
function onActivityPick(a: ActivityHit) {
  form.title = a.name;
  if (form.category === 'OTHER') form.category = a.category;
  form.placeName = a.address || a.place;
  form.latitude = a.latitude;
  form.longitude = a.longitude;
}
// Ein Adress-Vorschlag füllt den Ort mit der vollständigen Adresse (Treffpunkt, Abholort) und die Koordinaten.
function onAddressPick(a: AddressHit) {
  form.placeName = a.address || a.place;
  form.latitude = a.latitude;
  form.longitude = a.longitude;
}

async function save() {
  formError.value = null;
  saving.value = true;
  try {
    // Fremdsprachiger Ortsname ohne eigenen Titel: Übersetzung (Original) vorschlagen
    if (form.placeName && form.title.trim() === form.placeName.trim()) {
      form.title = await titleWithTranslation(form.placeName.trim());
    }
    const input = checkedActivity(form, tripCurrency.value);
    const target = editing.value;
    if (target === 'new') {
      const created = await api.addActivity(tripId, input);
      if (!newRemind.value && isExcursionWithTime.value) await api.setActivityReminder(tripId, created.id, false);
    } else if (target) await api.updateActivity(tripId, target.id, input);
    await reload();
    chosen.value = input.date;
    editing.value = null;
  } catch (e) {
    formError.value = (e as Error).message;
  } finally {
    saving.value = false;
  }
}

const deleting = ref<ActivityDto | null>(null);
const deleteAct = useAction();
async function doDelete() {
  await deleteAct.run(async () => {
    const target = deleting.value;
    if (!target) return;
    await api.removeActivity(tripId, target.id);
    items.value = items.value.filter((a) => a.id !== target.id);
    deleting.value = null;
  });
  // Schlägt es fehl (z. B. schon von jemand anderem gelöscht), zeigt die Liste wieder den Stand des Backends.
  if (deleteAct.error.value) await load();
}
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div v-if="!hasPeriod && !loadError" class="card mt-5 p-5">
      <p class="text-[1.0625rem] font-semibold">Noch keine Reisetage</p>
      <p class="row-sub mt-1">Aktivitäten gehören zu einem Reisetag – lege zuerst den Zeitraum der Reise fest.</p>
      <RouterLink v-if="canEdit" class="btn btn-tinted btn-block mt-4" :to="{ name: 'trip', params: { id: tripId } }">
        Reisedaten festlegen
      </RouterLink>
    </div>

    <template v-else>
      <BookingReviews class="mt-5" :trip-id="tripId" kind="ACTIVITY" :can-edit="canEdit" @imported="reload" />
      <div v-if="items.length" class="card mt-5 p-5">
        <p class="num text-[1.75rem] font-bold leading-none">
          {{ items.length }} <span class="text-[1.0625rem] font-normal text-muted">Aktivitäten geplant</span>
        </p>
        <p class="row-sub mt-2">
          <template v-if="plannedDays">
            {{ plannedDays }} {{ plannedDays === 1 ? 'Reisetag' : 'Reisetage' }} mit Programm – alle Mitreisenden sehen den Plan.
          </template>
          <template v-else>Noch kein Reisetag mit Programm.</template>
        </p>
      </div>
      <div v-else-if="!loadError" class="card mt-5 p-5">
        <p class="text-[1.0625rem] font-semibold">Noch nichts geplant</p>
        <p class="row-sub mt-1">
          Sammle Ausflüge, Sehenswürdigkeiten und Restaurants je Reisetag – alle Mitreisenden sehen den Plan.
        </p>
        <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Aktivität hinzufügen</button>
      </div>

      <!-- Einträge, deren Tag durch eine Änderung des Reisezeitraums herausgefallen ist (Review zu PR #49) -->
      <section v-if="outside.length" class="mt-4" aria-labelledby="activities-outside-heading">
        <h2 id="activities-outside-heading" class="text-[1.0625rem] font-semibold">Außerhalb des Reisezeitraums</h2>
        <p class="row-sub mt-1">
          {{ outside.length }} {{ outside.length === 1 ? 'Eintrag liegt' : 'Einträge liegen' }} nicht mehr in den Reisetagen der Reise –
          {{ outside.length === 1 ? 'er bleibt' : 'sie bleiben' }} gespeichert, {{ outside.length === 1 ? 'fehlt' : 'fehlen' }} aber im Tagesplan.
          <template v-if="canEdit">Ändere das Datum oder lösche, was nicht mehr passt.</template>
        </p>
        <ul class="group mt-3">
          <li v-for="a in outside" :key="a.id" class="px-4 py-3">
            <div class="grid gap-x-1 gap-y-1 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-start">
              <component
                :is="canEdit ? 'button' : 'div'"
                v-bind="canEdit ? { type: 'button', 'aria-label': `${a.title} bearbeiten` } : {}"
                class="min-w-0 text-left"
                :class="canEdit ? 'rounded-[var(--radius-card)] active:bg-fill' : ''"
                @click="canEdit && openForm(a)"
              >
                <span class="row-sub block">{{ dayLabel(a.date, true) }}</span>
                <span class="min-w-0 break-words text-[1.0625rem] font-semibold">{{ a.title }}</span>
                <span class="row-sub mt-0.5 block break-words">{{ describeActivity(a) }}</span>
                <span v-if="costLabel(a)" class="row-sub block">{{ costLabel(a) }}</span>
              </component>
              <div v-if="canEdit" class="-ml-2 flex gap-1 sm:-my-3 sm:ml-0">
                <button
                  type="button"
                  class="btn-plain shrink-0 !text-danger"
                  :aria-label="`${a.title} löschen`"
                  @click="deleting = a"
                >Löschen</button>
              </div>
            </div>
          </li>
        </ul>
      </section>

      <p class="section-label mt-5">Reisetag</p>
      <!-- Tagwahl (Option A): eine Zeile mit ‹ und ›; ein Tipp auf den Tagesnamen öffnet das Raster -->
      <div class="mt-1" role="group" aria-label="Reisetag wählen">
        <div class="flex items-center gap-1 rounded-[14px] bg-fill p-1">
          <button type="button" class="chip-btn" aria-label="Vorheriger Tag" :disabled="dayIndex <= 0" @click="stepDay(-1)">‹</button>
          <button
            type="button" class="flex min-w-0 flex-1 items-center justify-center gap-2 py-2 font-semibold" :aria-expanded="dayPickerOpen"
            aria-controls="reisetag-raster" @click="dayPickerOpen = !dayPickerOpen"
          >
            <span class="truncate">{{ day ? dayLabel(day) : '' }}</span>
            <span v-if="day === today" class="sr-only"> (heute)</span>
            <span aria-hidden="true" class="text-[var(--color-muted)]">{{ dayPickerOpen ? '▴' : '▾' }}</span>
          </button>
          <button type="button" class="chip-btn" aria-label="Nächster Tag" :disabled="dayIndex >= days.length - 1" @click="stepDay(1)">›</button>
        </div>
        <div v-if="dayPickerOpen" id="reisetag-raster" class="mt-2 grid grid-cols-4 gap-2">
          <button
            v-for="d in days" :key="d" type="button" class="chip-btn flex flex-col items-center justify-center py-1.5 leading-tight"
            :class="{ active: d === day }" :aria-pressed="d === day" @click="pickDay(d)"
          >
            {{ dayLabel(d) }}<span v-if="plannedPerDay.get(d)" class="text-[0.75rem] opacity-80">{{ plannedPerDay.get(d) }} Einträge</span>
          </button>
        </div>
      </div>

      <h2 class="mt-4 text-[1.25rem] font-bold">{{ heading }}</h2>
      <p class="row-sub mt-1">Einträge mit Uhrzeit stehen nach der Uhrzeit, Ideen ohne Uhrzeit danach.</p>

      <ul class="group mt-3">
        <li v-for="a in todays" :key="a.id" class="px-4 py-3">
          <div class="grid gap-x-1 gap-y-1 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-start">
            <component
              :is="canEdit ? 'button' : 'div'"
              v-bind="canEdit ? { type: 'button', 'aria-label': `${a.title} bearbeiten` } : {}"
              class="min-w-0 text-left"
              :class="canEdit ? 'rounded-[var(--radius-card)] active:bg-fill' : ''"
              @click="canEdit && openForm(a)"
            >
              <span class="flex items-baseline gap-2">
                <span v-if="a.startTime" class="w-[3.25rem] shrink-0 font-semibold tabular-nums text-accent">
                  {{ timeLabel(a.startTime) }}
                </span>
                <span v-else class="chip shrink-0">Idee</span>
                <span class="min-w-0 break-words text-[1.0625rem] font-semibold">{{ a.title }}</span>
              </span>
              <span class="row-sub mt-0.5 block break-words">{{ describeActivity(a) }}</span>
              <span v-if="costLabel(a)" class="row-sub block">{{ costLabel(a) }}</span>
            </component>
            <div v-if="a.link || canEdit" class="-ml-2 flex gap-1 sm:-my-3 sm:ml-0">
              <a
                v-if="a.link"
                class="btn-plain inline-flex shrink-0 items-center"
                :href="a.link"
                target="_blank"
                rel="noopener noreferrer"
                :aria-label="`Link zu „${a.title}“ öffnen`"
              >Link</a>
              <button
                v-if="canEdit"
                type="button"
                class="btn-plain shrink-0 !text-danger"
                :aria-label="`${a.title} löschen`"
                @click="deleting = a"
              >Löschen</button>
            </div>
          </div>
          <div v-if="canEdit && a.startTime == null && ideas.length > 1" class="mt-1 flex gap-1">
            <button
              type="button"
              class="btn-plain -ml-2"
              :aria-label="`${a.title} im Tagesplan nach oben`"
              :disabled="act.pending.value || ideaIndex(a) <= 0"
              @click="move(a, -1)"
            >↑ Nach oben</button>
            <button
              type="button"
              class="btn-plain"
              :aria-label="`${a.title} im Tagesplan nach unten`"
              :disabled="act.pending.value || ideaIndex(a) < 0 || ideaIndex(a) >= ideas.length - 1"
              @click="move(a, 1)"
            >↓ Nach unten</button>
          </div>
        </li>
        <li v-if="!todays.length" class="row row-sub">An diesem Tag steht noch nichts im Plan</li>
      </ul>
      <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>

      <button v-if="canEdit" class="btn btn-tinted btn-block mt-4" @click="openForm()">Aktivität hinzufügen</button>

      <section v-if="hasPeriod" class="mt-6" aria-label="Ideen rund um die Unterkunft">
        <p v-if="cruise?.kind === 'sea'" class="row-sub">Seetag mit der {{ cruise.ship }} – an diesem Tag gibt es keine Ideen an Land.</p>
        <p v-else-if="cruise?.kind === 'port' && !anchor" class="row-sub">
          {{ cruise.ship }} liegt in {{ cruise.call.placeName }}. Wähle den Hafen im Hafenplan aus der Ortssuche, dann gibt es Ideen rund um den Hafen.
        </p>
        <p v-else-if="!anchor" class="row-sub">Für diesen Tag ist keine Unterkunft eingetragen. Ideen gibt es, sobald du an diesem Tag übernachtest.</p>
        <template v-else>
          <p v-if="cruise?.kind === 'port'" class="row-sub mb-2">
            Landgang in {{ cruise.call.placeName }}<template v-if="berth"> · Liegezeit {{ berth }}</template>
          </p>
          <button
            type="button"
            class="btn btn-tinted btn-block"
            :aria-expanded="showNearby"
            @click="showNearby = !showNearby"
          >{{ showNearby ? 'Ideen ausblenden' : `Ideen rund um ${anchor.name}` }}</button>
          <template v-if="showNearby">
            <SightList
              :key="`s-${anchor.id}`"
              :trip-id="tripId"
              :lat="anchor.lat"
              :lon="anchor.lon"
              :start="detail.trip?.startDate"
              :end="detail.trip?.endDate"
              :currency="tripCurrency"
              :around="anchor.name"
              @adopted="reload"
            />
            <RestaurantList
              :key="`r-${anchor.id}`"
              :trip-id="tripId"
              :lat="anchor.lat"
              :lon="anchor.lon"
              :start="detail.trip?.startDate"
              :end="detail.trip?.endDate"
              :currency="tripCurrency"
              :around="anchor.name"
              @adopted="reload"
            />
          </template>
        </template>
      </section>
    </template>

    <Sheet v-if="editing" :title="editing === 'new' ? 'Aktivität hinzufügen' : 'Aktivität bearbeiten'" @close="editing = null">
      <form class="mt-2 grid gap-3" novalidate @submit.prevent="save">
        <div>
          <label for="activity-title" class="mb-1 block text-[0.8125rem] font-medium">Titel</label>
          <ActivitySearch
            input-id="activity-title" :autofocus="editing === 'new'" v-model="form.title" :near="searchNear" @pick="onActivityPick"
          />
        </div>
        <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Reisetag</span>
            <select v-model="form.date" class="field">
              <!-- Der Tag eines Eintrags außerhalb des Reisezeitraums bleibt wählbar, damit man ihn ändern kann -->
              <option v-if="form.date && !days.includes(form.date)" :value="form.date">
                {{ dayLabel(form.date, true) }} (außerhalb des Reisezeitraums)
              </option>
              <option v-for="d in days" :key="d" :value="d">{{ dayLabel(d, true) }}</option>
            </select>
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Uhrzeit (optional)</span>
            <input v-model="form.time" class="field" type="time" />
          </label>
        </div>
        <p class="row-sub -mt-1">Ohne Uhrzeit ist die Aktivität eine Idee und steht im Tagesplan unter den festen Einträgen.</p>
        <div>
          <label for="activity-place" class="mb-1 block text-[0.8125rem] font-medium">Ort oder Adresse (Treffpunkt, Abholort)</label>
          <AddressSearch input-id="activity-place" v-model="form.placeName" :near="searchNear" @pick="onAddressPick" />
        </div>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Kategorie</span>
          <select v-model="form.category" class="field">
            <option v-for="c in ACTIVITY_CATEGORIES" :key="c" :value="c">{{ CATEGORY_LABELS[c] }}</option>
          </select>
        </label>
        <label v-if="isExcursionWithTime" class="flex min-h-[44px] items-center gap-2 text-[0.9375rem]">
          <input :checked="remindOn" type="checkbox" class="h-5 w-5" @change="toggleReminder" />
          <span>Am Vortag erinnern</span>
        </label>

        <button
          type="button" class="btn-plain justify-self-start -ml-2" :aria-expanded="showExtras"
          aria-controls="activity-extras" @click="moreOpen = !moreOpen"
        >{{ showExtras ? 'Weitere Angaben ausblenden' : 'Weitere Angaben (Kosten, Buchung, Link, Notizen)' }}</button>
        <div id="activity-extras" v-if="showExtras" class="grid gap-3">
        <p class="section-label !mb-0 mt-1">Kosten</p>
        <div class="grid grid-cols-2 gap-2">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Betrag</span>
            <input v-model="form.amount" class="field" inputmode="decimal" placeholder="offen" autocomplete="off" />
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Währung</span>
            <select v-model="form.currency" class="field">
              <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
            </select>
          </label>
        </div>
        <div v-if="isForeign && form.amount.trim()" class="block">
          <label for="activity-rate" class="mb-1 block text-[0.8125rem] font-medium">Kurs: 1 {{ form.currency }} in {{ tripCurrency }}</label>
          <input id="activity-rate" v-model="form.rate" class="field" inputmode="decimal" placeholder="z. B. 0,085" autocomplete="off" />
          <RateSuggestion :from="form.currency" :to="tripCurrency" @apply="form.rate = $event" />
        </div>

        <p class="section-label !mb-0 mt-1">Buchung</p>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Status</span>
          <select v-model="form.bookingStatus" class="field">
            <option v-for="s in BOOKING_STATUSES" :key="s" :value="s">{{ BOOKING_STATUS_LABELS[s] }}</option>
          </select>
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Link</span>
          <input v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Notizen</span>
          <textarea v-model="form.notes" class="field" rows="2" placeholder="z. B. Tickets online vorbestellen"></textarea>
        </label>

        </div>

        <p v-if="formError" class="error-text !mx-0">{{ formError }}</p>
        <button class="btn btn-primary btn-block" type="submit" :disabled="saving || !form.title.trim()">
          {{ editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern' }}
        </button>
      </form>
    </Sheet>

    <ConfirmSheet
      v-if="deleting"
      title="Aktivität löschen?"
      :message="`„${deleting.title}“ wird für alle Mitreisenden aus dem Plan entfernt.`"
      confirm-label="Löschen"
      :pending="deleteAct.pending.value"
      :error="deleteAct.error.value"
      @confirm="doDelete"
      @close="deleting = null"
    />
  </div>
</template>
