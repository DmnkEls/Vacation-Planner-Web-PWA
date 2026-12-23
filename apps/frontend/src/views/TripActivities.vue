<script setup lang="ts">
import { anchorsOn } from '../lib/dayAnchors';
import { berthLabel, cruiseDay } from '../lib/dayPlace';
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';
import { api, type AccommodationOptionDto, type ActivityDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useFormErrors } from '../lib/useFormErrors';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { todayIso } from '../lib/format';
import { titleWithTranslation } from '../lib/placeNames';
import {
  ACTIVITY_CATEGORIES,
  BOOKING_STATUS_LABELS,
  BOOKING_STATUSES,
  CATEGORY_LABELS,
  activitiesOn,
  activityErrors,
  checkedActivity,
  dayLabel,
  dayTabs,
  initialDay,
  movedOrder,
  outsidePeriod,
  timeLabel,
  tourFormOf,
  tripDays,
  type ActivityForm,
} from '../lib/activities';
import type { AddressHit } from '../lib/lodgings';
import type { ActivityHit } from '../lib/activitySearch';
import RateSuggestion from '../components/RateSuggestion.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import ActivitySearch from '../components/ActivitySearch.vue';
import AddressSearch from '../components/AddressSearch.vue';
import TourStopsEditor from '../components/TourStopsEditor.vue';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import MoreFields from '../components/MoreFields.vue';
import SightList from '../components/SightList.vue';
import RestaurantList from '../components/RestaurantList.vue';
import ActivityRow from '../components/ActivityRow.vue';
import ActivitySheet from '../components/ActivitySheet.vue';
import DayPlan from '../components/DayPlan.vue';
import PlusIcon from '../components/PlusIcon.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import { useOpenNew } from '../lib/useOpenNew';

// Aktivitäten je Reisetag (#23): oben die Tage zum Antippen und Wischen, darunter der Plan des gewählten Tages. Lesen
// dürfen alle Mitreisenden, ändern nur OWNER und EDITOR – deren Knöpfe erscheinen deshalb nur mit `canEdit`.
const wide = useWide();
const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const items = ref<ActivityDto[]>([]);
const loaded = ref(false);
const loadError = ref<string | null>(null);
const today = todayIso();

const canEdit = computed(() => detail.canEdit);
const tripCurrency = computed(() => detail.trip?.currency ?? items.value[0]?.tripCurrency ?? 'EUR');
const days = computed(() => tripDays(detail.trip?.startDate, detail.trip?.endDate));
// Ideen rund um die Unterkunft des gewählten Tages (#109). Erst auf Tipp, weil das Backend dafür OpenStreetMap fragt.
const showNearby = ref(false);
const stays = ref<AccommodationOptionDto[]>([]);
const hasPeriod = computed(() => days.value.length > 0);
// Der Tag steht in der Adresse: Neuladen behält ihn, Links wie „Im Tagesplan ansehen“ landen richtig, „Zurück“ führt zur Reise.
const show = (date: string) => router.replace({ query: { ...route.query, date } });
/** Tag beim Öffnen der Seite. Er bleibt, auch wenn sein letzter Eintrag gelöscht wird. */
const firstDay = ref('');
const day = computed<string>({
  get: () => [route.query.date, firstDay.value].find((d): d is string => days.value.includes(String(d))) ?? days.value[0] ?? '',
  set: (date) => void show(date),
});
const tabs = computed(() => dayTabs(days.value, items.value, today));
/** Wechselt der Tag weiter unten auf der Seite (Link in den Ideen), kommt die Tagesleiste wieder ins Bild. */
const top = ref<HTMLElement | null>(null);
watch(day, () => void nextTick(() => top.value?.scrollIntoView?.({ block: 'nearest' })));
const todays = computed(() => activitiesOn(items.value, day.value));
const anchor = computed(() => anchorsOn(stays.value, day.value)[0] ?? null);
/** Kreuzfahrt an diesem Tag: Hafen mit Liegezeit oder Seetag. */
const cruise = computed(() => (day.value ? cruiseDay(stays.value, day.value) : null));
const berth = computed(() => (cruise.value?.kind === 'port' ? berthLabel(cruise.value.call) : null));
const ideas = computed(() => todays.value.filter((a) => a.startTime == null));
/**
 * Einträge, deren Tag nicht mehr im Reisezeitraum liegt (Review zu PR #49, Punkt 3): Der Zeitraum der Reise kann
 * sich später ändern, gespeichert bleibt alles. Sie stehen nicht in der Tagesleiste und in keinem Tagesplan –
 * deshalb zeigt sie die Seite gesondert, damit sie nicht unsichtbar liegen bleiben.
 */
const outside = computed(() => outsidePeriod(items.value, days.value));

async function load() {
  try {
    [items.value, stays.value] = await Promise.all([
      api.listActivities(tripId), api.listAccommodation(tripId).catch(() => stays.value),
    ]);
    firstDay.value ||= initialDay(days.value, items.value, today) ?? '';
    loadError.value = null;
    loaded.value = true;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

/** Nach jeder Änderung neu laden: das Backend kennt die Tagesplan-Reihenfolge, auch bei geänderter Uhrzeit. */
async function reload(): Promise<void> {
  items.value = await api.listActivities(tripId);
}

/** Im Detail geöffneter Eintrag; nach dem Bearbeiten stehen dort die neuen Werte. */
const openedId = ref<string | null>(null);
const opened = computed(() => items.value.find((a) => a.id === openedId.value) ?? null);
const rank = computed(() => ideas.value.findIndex((a) => a.id === openedId.value));

const order = useAction();
let queue: Promise<void> = Promise.resolve();
/** Eine Idee an einen anderen Platz: sofort zu sehen, gespeichert wird der Reihe nach, auch bei schnellem Umsortieren. */
function move(a: ActivityDto, to: number) {
  const ids = movedOrder(todays.value, a.id, to);
  if (!ids) return;
  items.value = items.value.map((x) => (ids.includes(x.id) ? { ...x, position: ids.indexOf(x.id) } : x));
  queue = queue.then(async () => {
    await order.run(() => api.orderActivities(tripId, a.date, ids));
    if (order.error.value) await load();
  });
}

const editing = ref<ActivityDto | 'new' | null>(null);
const saving = ref(false);
const formError = ref<string | null>(null);
const emptyForm = (): ActivityForm => ({
  date: day.value,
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
  stops: [],
  endPlace: '',
  endLatitude: null,
  endLongitude: null,
});
const form = reactive<ActivityForm>(emptyForm());
/** Beim Bearbeiten sind die weiteren Angaben offen, wenn schon etwas ausgefüllt ist. */
const hasExtras = computed(() => !!(form.amount.trim() || form.link.trim() || form.rate.trim()
  || form.notes.trim() || form.bookingStatus !== 'OPEN' || form.currency !== tripCurrency.value));
const errors = useFormErrors('activity', () => activityErrors(form, tripCurrency.value));
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
// In Reiserwährung ist das Kursfeld weg – ein alter Kurs darin würde das Speichern verhindern
watch(isForeign, (foreign) => { if (!foreign) form.rate = ''; });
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
      ...tourFormOf(a),
    } satisfies ActivityForm);
  }
  formError.value = null;
  errors.reset();
  editing.value = a ?? 'new';
}
useOpenNew(() => { if (canEdit.value && hasPeriod.value) openForm(); });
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
  if (!(await errors.validate())) return;
  saving.value = true;
  try {
    // Fremdsprachiger Ortsname ohne eigenen Titel: Übersetzung (Original) vorschlagen
    if (form.placeName && form.title.trim() === form.placeName.trim()) {
      form.title = await titleWithTranslation(form.placeName.trim());
    }
    const input = checkedActivity(form, tripCurrency.value);
    const target = editing.value;
    if (target === 'new') await api.addActivity(tripId, input);
    else if (target) await api.updateActivity(tripId, target.id, input);
    await reload();
    if (days.value.includes(input.date)) await show(input.date);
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
    <!-- „+“ steht neben dem Titel der Seite (TripLayout) -->
    <Teleport v-if="canEdit && hasPeriod" defer to="#trip-head-actions">
      <button type="button" class="btn-round" aria-label="Aktivität hinzufügen" @click="openForm()"><PlusIcon /></button>
    </Teleport>
    <p v-if="loadError" role="alert" class="error-text">{{ loadError }}</p>

    <div v-if="!hasPeriod && !loadError" class="card mt-4 p-4">
      <p class="font-semibold">Noch keine Reisetage</p>
      <p class="mt-1 text-[0.9375rem] text-muted">Aktivitäten gehören zu einem Reisetag. Leg zuerst den Zeitraum der Reise fest.</p>
      <RouterLink v-if="canEdit" class="btn btn-tinted btn-block mt-4" :to="{ name: 'trip', params: { id: tripId } }">
        Reisedaten festlegen
      </RouterLink>
    </div>
    <!-- Bis der Plan da ist, hält ein Platzhalter die Höhe, damit nichts nach unten springt (CLS). -->
    <div v-else-if="!loaded" class="mt-4 min-h-[30rem]" role="status" :aria-busy="!loadError"><span v-if="!loadError" class="sr-only">Aktivitäten werden geladen …</span></div>

    <template v-else>
      <div ref="top" class="scroll-mt-24 pt-4">
        <SegmentedTabs v-model="day" class="lg:w-fit lg:max-w-full" scroll :tabs="tabs" label="Reisetag" prefix="day" />
      </div>
    </template>

    <!-- Am Computer steht der Plan links und die Ideensuche rechts -->
    <div class="cols">
      <div>
        <template v-if="hasPeriod && loaded">
          <div id="day-panel" role="tabpanel" :aria-labelledby="`day-tab-${day}`">
            <DayPlan :activities="todays" :can-edit="canEdit" :trip-empty="!items.length" @open="openedId = $event" @move="move" @add="openForm()" />
          </div>
          <p v-if="order.error.value" role="alert" class="error-text">{{ order.error.value }}</p>
        </template>

        <!-- Einträge, deren Tag durch eine Änderung des Reisezeitraums herausgefallen ist (Review zu PR #49) -->
        <section v-if="outside.length" aria-labelledby="activities-outside-heading">
          <h2 id="activities-outside-heading" class="section-label">Außerhalb des Reisezeitraums</h2>
          <ul class="group">
            <li v-for="a in outside" :key="a.id" class="flex"><ActivityRow :activity="a" dated @click="openedId = a.id" /></li>
          </ul>
          <p class="row-sub mt-2 px-4">
            {{ outside.length === 1 ? 'Dieser Tag gehört' : 'Diese Tage gehören' }} nicht mehr zur Reise.
            <template v-if="canEdit">Ändere das Datum oder lösche, was nicht mehr passt.</template>
          </p>
        </section>
      </div>

      <section v-if="hasPeriod && loaded" class="mt-6 lg:mt-0" aria-label="Ideen rund um die Unterkunft">
        <template v-if="wide">
          <h2 class="section-label">Ideen in der Nähe</h2>
          <p v-if="anchor && cruise?.kind !== 'port'" class="row-sub mb-3 px-4">Unternehmungen und Restaurants rund um {{ anchor.name }}.</p>
        </template>
        <p v-if="cruise?.kind === 'sea'" class="row-sub px-4">Seetag mit der {{ cruise.ship }} – an diesem Tag gibt es keine Ideen an Land.</p>
        <p v-else-if="cruise?.kind === 'port' && !anchor" class="row-sub px-4">
          {{ cruise.ship }} liegt in {{ cruise.call.placeName }}. Wähle den Hafen im Hafenplan aus der Ortssuche, dann gibt es Ideen rund um den Hafen.
        </p>
        <p v-else-if="!anchor" class="row-sub px-4">Für diesen Tag ist keine Unterkunft eingetragen. Ideen gibt es, sobald du an diesem Tag übernachtest.</p>
        <template v-else>
          <p v-if="cruise?.kind === 'port'" class="row-sub mb-2 px-4">
            Landgang in {{ cruise.call.placeName }}<template v-if="berth"> · Liegezeit {{ berth }}</template>
          </p>
          <button
            type="button"
            class="btn btn-tinted btn-block"
            :aria-expanded="showNearby"
            @click="showNearby = !showNearby"
          >{{ showNearby ? 'Ideen in der Nähe ausblenden' : 'Ideen in der Nähe suchen' }}</button>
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
              :day="day"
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
              :day="day"
              @adopted="reload"
            />
          </template>
        </template>
      </section>
    </div>

    <ActivitySheet
      v-if="opened" :activity="opened" :can-edit="canEdit" :rank="rank" :ideas="ideas.length"
      @close="openedId = null" @edit="openForm(opened)" @move="move(opened, $event)" @remove="deleting = opened"
    />

    <Sheet v-if="editing" form :title="editing === 'new' ? 'Neue Aktivität' : 'Aktivität bearbeiten'" @close="editing = null">
      <FormBody :submit-label="editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern'" :errors="errors" :error="formError" :pending="saving" @submit="save">
        <div class="grid grid-cols-2 gap-2" role="group" aria-label="Art des Eintrags">
          <button
            type="button" class="opt-card" :class="{ 'opt-card-on': form.category !== 'TOUR' }"
            :aria-pressed="form.category !== 'TOUR'" @click="form.category = form.category === 'TOUR' ? 'OTHER' : form.category"
          >
            <span class="block text-[0.9375rem] font-semibold">Programmpunkt</span>
            <span class="row-sub">Ein Ort, ein Termin</span>
          </button>
          <button
            type="button" class="opt-card" :class="{ 'opt-card-on': form.category === 'TOUR' }"
            :aria-pressed="form.category === 'TOUR'" @click="form.category = 'TOUR'"
          >
            <span class="block text-[0.9375rem] font-semibold">Tour</span>
            <span class="row-sub">Mehrere Stopps</span>
          </button>
        </div>
        <FormField v-slot="{ attrs }" name="title" label="Titel">
          <ActivitySearch v-bind="attrs" v-model="form.title" :autofocus="editing === 'new'" :near="searchNear" @pick="onActivityPick" />
        </FormField>
        <div class="grid grid-cols-[3fr_2fr] items-start gap-3">
          <FormField v-slot="{ attrs }" name="date" label="Reisetag">
            <select v-bind="attrs" v-model="form.date" class="field">
              <!-- Der Tag eines Eintrags außerhalb des Reisezeitraums bleibt wählbar, damit man ihn ändern kann -->
              <option v-if="form.date && !days.includes(form.date)" :value="form.date">
                {{ dayLabel(form.date, true) }} (außerhalb des Reisezeitraums)
              </option>
              <option v-for="d in days" :key="d" :value="d">{{ dayLabel(d, true) }}</option>
            </select>
          </FormField>
          <FormField v-slot="{ attrs }" name="time" label="Uhrzeit">
            <input v-bind="attrs" v-model="form.time" class="field num" type="time" />
          </FormField>
        </div>
        <p class="row-sub -mt-2">Ohne Uhrzeit ist es eine Idee und steht unter dem festen Plan.</p>
        <FormField v-slot="{ attrs }" name="place" :label="form.category === 'TOUR' ? 'Startpunkt' : 'Ort'" optional>
          <AddressSearch v-bind="attrs" v-model="form.placeName" :near="searchNear" placeholder="Adresse oder Treffpunkt" @pick="onAddressPick" />
        </FormField>
        <TourStopsEditor v-if="form.category === 'TOUR'" :form="form" :start="searchNear" />

        <MoreFields
          :sub="form.category === 'TOUR' ? 'Kosten, Buchung, Link, Notizen' : 'Kategorie, Kosten, Buchung, Link, Notizen'"
          :open="editing !== 'new' && hasExtras"
        >
          <FormField v-if="form.category !== 'TOUR'" v-slot="{ attrs }" name="category" label="Kategorie">
            <select v-bind="attrs" v-model="form.category" class="field">
              <option v-for="c in ACTIVITY_CATEGORIES.filter((x) => x !== 'TOUR')" :key="c" :value="c">{{ CATEGORY_LABELS[c] }}</option>
            </select>
          </FormField>
          <div class="grid grid-cols-2 items-start gap-3">
            <FormField v-slot="{ attrs }" name="amount" label="Kosten">
              <input v-bind="attrs" v-model="form.amount" class="field num" inputmode="decimal" placeholder="z. B. 12,50" autocomplete="off" />
            </FormField>
            <FormField v-slot="{ attrs }" name="currency" label="Währung">
              <select v-bind="attrs" v-model="form.currency" class="field">
                <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
              </select>
            </FormField>
          </div>
          <FormField v-if="isForeign && form.amount.trim()" v-slot="{ attrs }" name="rate" :label="`Kurs: 1 ${form.currency} in ${tripCurrency}`">
            <input v-bind="attrs" v-model="form.rate" class="field num" inputmode="decimal" placeholder="z. B. 0,085" autocomplete="off" />
            <RateSuggestion :from="form.currency" :to="tripCurrency" @apply="form.rate = $event" />
          </FormField>
          <FormField v-slot="{ attrs }" name="bookingStatus" label="Buchung">
            <select v-bind="attrs" v-model="form.bookingStatus" class="field">
              <option v-for="s in BOOKING_STATUSES" :key="s" :value="s">{{ BOOKING_STATUS_LABELS[s] }}</option>
            </select>
          </FormField>
          <FormField v-slot="{ attrs }" name="link" label="Link">
            <input v-bind="attrs" v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
          </FormField>
          <FormField v-slot="{ attrs }" name="notes" label="Notizen">
            <textarea v-bind="attrs" v-model="form.notes" class="field" rows="2" placeholder="z. B. Tickets online vorbestellen"></textarea>
          </FormField>
        </MoreFields>
      </FormBody>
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
