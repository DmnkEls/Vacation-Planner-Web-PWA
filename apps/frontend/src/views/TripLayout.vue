<script setup lang="ts">
import DateRangeField from '../components/DateRangeField.vue';
import { prefetchPackingSuggestions } from '../lib/packingPrefetch';
import RouteLoader from '../components/RouteLoader.vue';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router';
import { api, type ActivityDto, type TripDto, type TripStatus } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange, shortPlace } from '../lib/format';
import { leavingPeriod } from '../lib/activities';
import { STATUS_TEXTS } from '../lib/offline';
import {
  STATUS_LABELS, confirmMessage, needsConfirm, nextStatuses, statusActionLabel, statusChipClass,
} from '../lib/tripStatus';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PeriodWarning from '../components/PeriodWarning.vue';
import ReservePeriodSheet from '../components/ReservePeriodSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import PlusIcon from '../components/PlusIcon.vue';
import type { Place } from '../lib/weather';
import { sectionTitle, TRIP_SECTIONS } from '../lib/tripSections';
import { useWide } from '../lib/useWide';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const trips = useTripsStore();
const id = computed(() => String(route.params.id));
// Übersicht mit großem Kopf (Inhalt in TripOverview); Unterseiten mit kompaktem Kopf (#85)
const pageTitle = computed(() => sectionTitle(route.name));
/** Am Computer bleibt der Kopf der Reise auf allen Seiten stehen, darunter die Bereiche als Reiter. */
const wide = useWide();
const isMap = computed(() => route.name === 'trip-map');
/** Vollflächige Unterseiten mit eigener Überschrift: Heute-Modus und am Handy die Karte. */
const bare = computed(() => route.name === 'trip-today' || (isMap.value && !wide.value));
/** Unterseite mit kompaktem Kopf am Handy: Der Titel ist der Bereich. */
const compact = computed(() => !!pageTitle.value && !wide.value);
const tabs = [{ name: 'trip', label: 'Übersicht' }, ...TRIP_SECTIONS];

watch(id, (v) => detail.load(v), { immediate: true });

// Beim Zurückkehren in den Tab neu laden (Änderungen anderer Teilnehmer).
function onVisible() {
  if (document.visibilityState === 'visible') detail.load(id.value);
}
document.addEventListener('visibilitychange', onVisible);
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisible));

useReloadOnSync(() => detail.load(id.value));

/** „+“ der Übersicht: Auswahl, was hinzukommt (TripOverview). */
const adding = ref(false);
watch(() => route.fullPath, () => { adding.value = false; });
const menu = ref(false);
const editing = ref(false);
const deleting = ref(false);
/** Rückfrage offen: Zeitraum einer gebuchten Reise ändern? */
const confirmingPeriod = ref(false);
/** Status, für den die Rückfrage offen steht. */
const pendingStatus = ref<TripStatus | null>(null);
const form = reactive({ title: '', destination: '', startDate: '', endDate: '', latitude: null as number | null, longitude: null as number | null });
function pick(p: Place | null) {
  form.latitude = p?.latitude ?? null;
  form.longitude = p?.longitude ?? null;
}
const edit = useAction();
const statusAction = useAction();
const del = useAction();
// Zeitraum reservieren (#18): Auswahl aus den gesammelten Zeiträumen
const reserving = ref(false);

const status = computed<TripStatus>(() => detail.trip?.status ?? 'IDEA');
/** „Algarve · 25. Feb. – 11. März 2027 · in 64 Tagen“ */
const subtitle = computed(() => {
  const x = detail.trip;
  return x ? [shortPlace(x.destination), formatRange(x.startDate, x.endDate), countdownLabel(x.startDate, x.endDate)].filter(Boolean).join(' · ') : '';
});
const statusLabel = computed(() => STATUS_LABELS[status.value] ?? status.value);
const next = computed(() => nextStatuses(status.value));
// Archivierte Reisen sind schreibgeschützt, bis sie reaktiviert werden (#15)
const editable = computed(() => status.value !== 'ARCHIVED');

function openEdit() {
  const t = detail.trip;
  if (!t) return;
  Object.assign(form, { title: t.title, destination: t.destination ?? '', startDate: t.startDate ?? '', endDate: t.endDate ?? '', latitude: t.latitude ?? null, longitude: t.longitude ?? null });
  edit.error.value = null;
  confirmingPeriod.value = false;
  menu.value = false;
  editing.value = true;
  loadActivities();
}

// Aktivitäten der Reise – nur für den Hinweis auf Einträge, die durch einen neuen Zeitraum aus dem Reisezeitraum
// fallen (Review zu PR #49, Punkt 3). Scheitert das Lesen, fehlt nur der Hinweis; das Formular funktioniert weiter.
const activities = ref<ActivityDto[]>([]);
let activitiesLoad = 0;
async function loadActivities() {
  const seq = ++activitiesLoad;
  const t = detail.trip;
  if (!t) return;
  try {
    const list = await api.listActivities(t.id);
    if (seq === activitiesLoad) activities.value = list;
  } catch {
    if (seq === activitiesLoad) activities.value = [];
  }
}
/** true, wenn der eingetippte Zeitraum vom gespeicherten abweicht. */
function periodChanges(t: TripDto): boolean {
  return (form.startDate || undefined) !== (t.startDate ?? undefined) || (form.endDate || undefined) !== (t.endDate ?? undefined);
}
/** Aktivitäten, die durch den eingetippten Zeitraum aus dem Reisezeitraum fallen (nur bei geändertem Zeitraum). */
const leaving = computed(() => {
  const t = detail.trip;
  if (!t || !editing.value || !periodChanges(t)) return [];
  return leavingPeriod(activities.value, t.startDate, t.endDate, form.startDate, form.endDate);
});
const periodConfirmMessage = computed(() => {
  const base = status.value === 'BOOKED'
    ? 'Diese Reise ist gebucht. Unterkünfte und Strecken passen eventuell nicht mehr zum neuen Zeitraum.'
    : 'Diese Reise ist reserviert. Der neue Zeitraum gilt ab sofort bei allen Teilnehmern als belegt, der bisherige wird frei.';
  if (!leaving.value.length) return base;
  return `${base} Zudem ${leaving.value.length === 1 ? `fällt 1 Aktivität` : `fallen ${leaving.value.length} Aktivitäten`} aus dem Reisezeitraum.`;
});

async function saveEdit() {
  const t = detail.trip;
  if (!t) return;
  if ((t.status === 'BOOKED' || t.status === 'RESERVED') && periodChanges(t) && !confirmingPeriod.value) {
    // Zeitraum einer gebuchten oder reservierten Reise: nur bewusst ändern
    confirmingPeriod.value = true;
    return;
  }
  const updated = await edit.run(() =>
    api.updateTrip(t.id, {
      title: form.title.trim(),
      destination: form.destination.trim() || undefined,
      // PUT ersetzt alles – ohne Ortstreffer (oder ohne Ziel) fallen die Koordinaten weg
      latitude: form.destination.trim() ? form.latitude : null,
      longitude: form.destination.trim() ? form.longitude : null,
      startDate: form.startDate || undefined,
      endDate: form.endDate || undefined,
      version: t.version,
      ...(confirmingPeriod.value ? { confirmPeriodChange: true } : {}),
    }),
  );
  confirmingPeriod.value = false;
  if (updated) {
    const before = t;
    detail.trip = updated;
    editing.value = false;
    // Ziel oder Zeitraum geändert: neue Packvorschläge im Hintergrund vorbereiten (#151)
    if (before.destination !== updated.destination || before.startDate !== updated.startDate || before.endDate !== updated.endDate) {
      void prefetchPackingSuggestions(updated);
    }
    trips.load();
  } else {
    // z. B. Konflikt (jemand war schneller): aktuellen Stand laden, damit man neu ansetzen kann
    await detail.load(id.value);
  }
}
function pickStatus(to: TripStatus) {
  if (to === 'RESERVED') {
    // Reservieren fragt zuerst, für welchen der gesammelten Zeiträume (#18)
    menu.value = false;
    reserving.value = true;
    return;
  }
  if (needsConfirm(status.value, to)) {
    statusAction.error.value = null;
    pendingStatus.value = to;
    return;
  }
  void changeStatus(to);
}
async function changeStatus(to: TripStatus) {
  const t: TripDto | null = detail.trip;
  if (!t) return;
  const updated = await statusAction.run(() => api.changeTripStatus(t.id, to));
  if (updated) {
    detail.trip = updated;
    pendingStatus.value = null;
    menu.value = false;
    trips.load();
  }
}
async function confirmStatus() {
  if (pendingStatus.value) await changeStatus(pendingStatus.value);
}
async function doDelete() {
  const t = detail.trip;
  if (!t) return;
  const done = await del.run(async () => { await trips.remove(t.id); return true; });
  if (done) router.replace({ name: 'trips' });
}
</script>

<template>
  <section>
    <!-- Zurück; am Computer übernehmen das Seitenleiste und Reiter -->
    <template v-if="!wide || bare">
      <button
        v-if="(pageTitle || bare) && detail.trip"
        class="btn-plain -ml-2 inline-flex max-w-full items-center gap-1"
        @click="router.push({ name: 'trip', params: { id } })"
      >
        <svg width="10" height="17" viewBox="0 0 10 17" fill="none" class="shrink-0" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
        <span class="truncate">{{ detail.trip.title }}</span>
      </button>
      <button v-else class="btn-plain -ml-2 inline-flex items-center gap-2" @click="router.push({ name: 'trips' })">
        <svg width="10" height="17" viewBox="0 0 10 17" fill="none" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
        Reisen
      </button>
    </template>

    <div v-if="detail.error" class="mt-6">
      <p class="error-text">{{ detail.error }}</p>
      <button v-if="detail.error === STATUS_TEXTS[404]" class="btn btn-tinted mt-3 w-full lg:w-auto" @click="router.push({ name: 'trips' })">Zu meinen Reisen</button>
    </div>
    <RouteLoader v-else-if="!detail.trip" class="mt-8" />

    <!-- Heute-Modus und am Handy die Karte: volle Fläche, keine Kacheln der Reise -->
    <RouterView v-else-if="bare" />

    <template v-else>
      <div class="trip-frame">
        <div class="mt-1 flex items-start justify-between gap-3 px-1">
          <!-- Ein Bereichsname bricht nie mitten im Wort um („Aktivitäten“ bei 320 px), ein langer Reisename schon -->
          <div :class="{ 'min-w-0': !compact }">
            <!-- Am Handy ist auf Unterseiten der Bereich der Titel (#85) -->
            <h1 v-if="compact" class="large-title">{{ pageTitle }}</h1>
            <h1 v-else class="large-title line-clamp-3 break-words" :title="detail.trip.title">{{ detail.trip.title }}<span v-if="pageTitle" class="sr-only">: {{ pageTitle }}</span></h1>
          </div>
          <div v-if="detail.canEdit" class="flex shrink-0 gap-2">
            <!-- Hierhin setzt eine Unterseite ihr „+“ (Teleport, z. B. TripCosts) -->
            <div id="trip-head-actions" class="contents"></div>
            <button v-if="editable && !pageTitle" :class="wide ? 'btn btn-primary gap-2 !text-[1rem]' : 'btn-round'" :aria-label="wide ? undefined : 'Hinzufügen'" @click="adding = true">
              <PlusIcon /><template v-if="wide">Hinzufügen</template>
            </button>
            <button class="btn-round" aria-label="Reise-Menü" @click="menu = true">•••</button>
          </div>
        </div>
        <div v-if="!compact" class="px-1 lg:flex lg:flex-wrap lg:items-center lg:gap-x-3">
          <p class="mt-1 break-words text-[0.9375rem] text-muted">{{ subtitle }}</p>
          <p class="mt-2 flex flex-wrap gap-2 lg:mt-1">
            <span class="chip" :class="statusChipClass(status)">{{ statusLabel }}</span>
            <span v-if="detail.myRole === 'VIEWER'" class="chip">Nur ansehen</span>
          </p>
        </div>
        <nav v-if="wide" class="seg seg-scroll seg-nav mt-4" aria-label="Bereiche der Reise">
          <RouterLink v-for="t in tabs" :key="t.name" :to="{ name: t.name, params: { id } }">{{ t.label }}</RouterLink>
        </nav>
      </div>

      <div v-if="pageTitle" :class="{ 'trip-frame': !isMap }"><RouterView /></div>
      <div v-else class="trip-frame"><RouterView v-model:adding="adding" /></div>
    </template>

    <!-- Menü: Status wechseln, bearbeiten, löschen -->
    <Sheet v-if="menu" title="Reise" view @close="menu = false">
      <p class="section-label !mt-2">Status: {{ statusLabel }}</p>
      <div v-if="next.length" class="group">
        <button
          v-for="to in next"
          :key="to"
          class="row w-full text-left text-accent"
          :disabled="statusAction.pending.value"
          @click="pickStatus(to)"
        >{{ statusActionLabel(status, to) }}</button>
      </div>
      <p v-if="statusAction.error.value" role="alert" class="error-text !mx-0">{{ statusAction.error.value }}</p>

      <div class="group mt-2">
        <button
          class="row w-full text-left"
          :class="editable ? 'text-accent' : 'text-muted'"
          :disabled="!editable"
          @click="openEdit"
        >Bearbeiten</button>
        <button v-if="detail.isOwner" class="row w-full text-left text-danger" @click="menu = false; deleting = true">Reise löschen</button>
      </div>
      <p v-if="!editable" class="row-sub px-4 py-2">Eine archivierte Reise ist schreibgeschützt. Reaktivieren macht sie wieder bearbeitbar.</p>
    </Sheet>

    <Sheet v-if="editing" form title="Reise bearbeiten" @close="editing = false">
      <FormBody submit-label="Änderungen sichern" :error="edit.error.value" :pending="edit.pending.value" :disabled="!form.title.trim()" @submit="saveEdit()">
        <FormField v-slot="{ attrs }" name="title" label="Titel">
          <input v-bind="attrs" v-model="form.title" placeholder="z. B. Portugal 2027" class="field" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="destination" label="Reiseziel" optional>
          <PlaceSearch v-bind="attrs" v-model="form.destination" placeholder="Stadt oder Region" :located="form.latitude !== null" @pick="pick" />
        </FormField>
        <FormField v-slot="{ attrs }" name="period" label="Zeitraum" optional>
          <DateRangeField v-bind="attrs" v-model:start="form.startDate" v-model:end="form.endDate" title="Zeitraum" variant="field" clearable />
        </FormField>
        <PeriodWarning
          :activities="activities"
          :current-start="detail.trip?.startDate"
          :current-end="detail.trip?.endDate"
          :next-start="form.startDate || undefined"
          :next-end="form.endDate || undefined"
        />
        <p v-if="status === 'BOOKED' || status === 'RESERVED'" class="row-sub">
          {{ status === 'BOOKED'
            ? 'Der Zeitraum einer gebuchten Reise ist geschützt – Änderungen fragen nach.'
            : 'Der reservierte Zeitraum gilt bei allen Teilnehmern als belegt – Änderungen fragen nach.' }}
        </p>
      </FormBody>
    </Sheet>

    <!-- Rückfrage: Zeitraum einer gebuchten oder reservierten Reise ändern -->
    <ConfirmSheet
      v-if="confirmingPeriod"
      title="Zeitraum ändern?"
      variant="primary"
      :message="periodConfirmMessage"
      :confirm-label="status === 'BOOKED' ? 'Zeitraum trotzdem ändern' : 'Reservierten Zeitraum ändern'"
      :pending="edit.pending.value"
      :error="edit.error.value"
      @confirm="saveEdit"
      @close="confirmingPeriod = false"
    />

    <!-- Zeitraum reservieren (#18): Wahl aus den gesammelten Zeiträumen -->
    <ReservePeriodSheet v-if="reserving" :trip-id="id" @close="reserving = false" />

    <!-- Rückfrage: Status zurück oder archivieren -->
    <ConfirmSheet
      v-if="pendingStatus"
      :title="`${statusActionLabel(status, pendingStatus)}?`"
      :variant="pendingStatus === 'PLANNED' ? 'primary' : 'danger'"
      :message="confirmMessage(status, pendingStatus)"
      :confirm-label="statusActionLabel(status, pendingStatus)"
      :pending="statusAction.pending.value"
      :error="statusAction.error.value"
      @confirm="confirmStatus"
      @close="pendingStatus = null; statusAction.error.value = null"
    />

    <ConfirmSheet
      v-if="deleting"
      title="Reise löschen?"
      message="Die Reise samt Ausgaben, Unterkunfts-Optionen, Packliste und Teilnehmern wird für alle gelöscht. Das lässt sich nicht rückgängig machen."
      confirm-label="Endgültig löschen"
      :pending="del.pending.value"
      :error="del.error.value"
      @confirm="doDelete"
      @close="deleting = false"
    />
  </section>
</template>
