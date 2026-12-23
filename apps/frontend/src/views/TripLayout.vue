<script setup lang="ts">
import DateRangeField from '../components/DateRangeField.vue';
import { prefetchPackingSuggestions } from '../lib/packingPrefetch';
import RouteLoader from '../components/RouteLoader.vue';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter, RouterLink, RouterView } from 'vue-router';
import { api, type ActivityDto, type TripDto, type TripStatus } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange, todayIso } from '../lib/format';
import { leavingPeriod } from '../lib/activities';
import { openPayments } from '../lib/budget';
import { STATUS_TEXTS } from '../lib/offline';
import {
  STATUS_LABELS, confirmMessage, needsConfirm, nextStatuses, statusActionLabel, statusChipClass,
} from '../lib/tripStatus';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PeriodWarning from '../components/PeriodWarning.vue';
import ReservePeriodSheet from '../components/ReservePeriodSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import type { Place } from '../lib/weather';
import { TRIP_SECTIONS, sectionTitle, type TripSectionName } from '../lib/tripSections';

// Symbole der Bereichs-Kacheln (Linien-Icons, 24er-Raster, ohne Icon-Bibliothek)
const CAL = 'M3 6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM3 10h18M8 2v4M16 2v4';
const SECTION_ICONS: Record<TripSectionName, string[]> = {
  'trip-costs': ['M4 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7zM4 7V6a2 2 0 0 1 2-2h11', 'M17 13.5h.01'],
  'trip-accommodation': ['M3 18V6M3 14h18v4M21 14v-2a3 3 0 0 0-3-3h-6v5', 'M7 11.5h.01'],
  'trip-routes': ['M6 19h.01M18 5h.01', 'M6 19L18 5'],
  'trip-activities': [CAL],
  'trip-map': ['M9 4L3 6v14l6-2 6 2 6-2V4l-6 2zM9 4v14M15 6v14'],
  'trip-packing': ['M7 21V9a3 3 0 0 1 3-3h4a3 3 0 0 1 3 3v12a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1zM9 6V4h6v2M7 13h10'],
  'trip-deadlines': [CAL, 'M9 15l2 2 4-4'],
  'trip-people': ['M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM3 21v-1a6 6 0 0 1 12 0v1M16 5a3 3 0 0 1 0 6M21 21v-1a5 5 0 0 0-4-4.9'],
};

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const trips = useTripsStore();
const id = computed(() => String(route.params.id));
// Übersicht mit großem Kopf und Bereichsliste; Unterseiten mit kompaktem Kopf (#85)
const pageTitle = computed(() => sectionTitle(route.name));
/** Vollflächige Unterseiten ohne Überschrift: Heute-Modus und Karte. Die Karte hat ihren eigenen Rücksprung. */
const bare = computed(() => route.name === 'trip-today' || route.name === 'trip-map');
const peopleCount = computed(() => detail.participants.length);
/** Kacheln der Übersicht: Karte zuerst, dann die übrigen Bereiche in fester Reihenfolge. */
const OVERVIEW_TILES = [
  ...TRIP_SECTIONS.filter((s) => s.name === 'trip-map'),
  ...TRIP_SECTIONS.filter((s) => s.name !== 'trip-map'),
];
/** Laufende Reise: der heutige Tag liegt zwischen Beginn und Ende, sonst fehlt die Heute-Kachel. */
const runningToday = computed(() => {
  const t = detail.trip;
  if (!t?.startDate || t.status === 'IDEA') return false;
  const today = todayIso();
  return t.startDate <= today && (t.endDate ?? t.startDate) >= today;
});

watch(id, (v) => detail.load(v), { immediate: true });

/** Zahlen für die Status-Zeilen der Kacheln; fehlt eine Abfrage, bleibt die Zeile leer. */
const tileCounts = ref({ openPayments: 0, undecided: 0, routes: 0, activities: 0, undated: 0 });
async function loadTileCounts() {
  const [budget, stays, rs, acts] = await Promise.all([
    api.getBudget(id.value).catch(() => null),
    api.listAccommodation(id.value).catch(() => []),
    api.listRoutes(id.value).catch(() => []),
    api.listActivities(id.value).catch(() => []),
  ]);
  tileCounts.value = {
    openPayments: budget ? openPayments(budget).length : 0,
    undecided: stays.filter((o) => o.status === 'FAVORITE' || o.status === 'WATCHING').length,
    routes: rs.length,
    activities: acts.length,
    undated: acts.filter((a) => !a.startTime).length,
  };
}
watch(id, loadTileCounts, { immediate: true });

/** Status-Zeile einer Kachel: nur, wenn es etwas zu sagen gibt. `warn`: offener Punkt. */
function tileStatus(name: TripSectionName): { text: string; warn: boolean } | null {
  const c = tileCounts.value;
  const n = (k: number, one: string, many: string) => (k === 1 ? `1 ${one}` : `${k} ${many}`);
  switch (name) {
    case 'trip-costs':
      return c.openPayments ? { text: n(c.openPayments, 'Zahlung offen', 'Zahlungen offen'), warn: true } : null;
    case 'trip-accommodation':
      return c.undecided ? { text: n(c.undecided, 'Option ohne Entscheidung', 'Optionen ohne Entscheidung'), warn: true } : null;
    case 'trip-activities':
      if (c.undated) return { text: `${c.undated} ohne Uhrzeit`, warn: false };
      return c.activities ? { text: n(c.activities, 'Eintrag', 'Einträge'), warn: false } : null;
    case 'trip-routes':
      return c.routes ? { text: n(c.routes, 'Strecke', 'Strecken'), warn: false } : null;
    default:
      return null;
  }
}

// Beim Zurückkehren in den Tab neu laden (Änderungen anderer Teilnehmer).
function onVisible() {
  if (document.visibilityState === 'visible') detail.load(id.value);
}
document.addEventListener('visibilitychange', onVisible);
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisible));

useReloadOnSync(() => detail.load(id.value));
useReloadOnSync(loadTileCounts);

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
    <button
      v-if="(pageTitle || bare) && detail.trip && route.name !== 'trip-map'"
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

    <div v-if="detail.error" class="mt-6">
      <p class="error-text">{{ detail.error }}</p>
      <button v-if="detail.error === STATUS_TEXTS[404]" class="btn btn-tinted mt-3 w-full" @click="router.push({ name: 'trips' })">Zu meinen Reisen</button>
    </div>
    <RouteLoader v-else-if="!detail.trip" class="mt-8" />

    <!-- Heute-Modus und Karte: volle Fläche, keine Kacheln der Reise -->
    <RouterView v-else-if="bare" />

    <!-- Unterseite: kompakter Kopf, der Titel ist der Bereich (#85) -->
    <template v-else-if="pageTitle">
      <div class="mt-1 flex items-start justify-between gap-3 px-1">
        <h1 class="large-title">{{ pageTitle }}</h1>
        <button v-if="detail.canEdit" class="btn btn-tinted hit-44 !min-h-[36px] shrink-0 !px-3" aria-label="Reise-Menü" @click="menu = true">•••</button>
      </div>
      <RouterView />
    </template>

    <template v-else>
      <div class="mt-1 flex items-start justify-between gap-3 px-1">
        <div class="min-w-0">
          <h1 class="large-title line-clamp-3 break-words" :title="detail.trip.title">{{ detail.trip.title }}</h1>
          <div class="mt-1 text-[0.9375rem] text-muted">
            <p v-if="detail.trip.destination" class="break-words">{{ detail.trip.destination }}</p>
            <p class="num whitespace-nowrap">{{ formatRange(detail.trip.startDate, detail.trip.endDate) }}</p>
          </div>
          <p class="mt-2 flex flex-wrap gap-2">
            <span class="chip" :class="statusChipClass(status)">{{ statusLabel }}</span>
            <span v-if="countdownLabel(detail.trip.startDate, detail.trip.endDate)" class="chip">{{ countdownLabel(detail.trip.startDate, detail.trip.endDate) }}</span>
            <span v-if="detail.myRole === 'VIEWER'" class="chip">Nur ansehen</span>
          </p>
        </div>
        <button v-if="detail.canEdit" class="btn btn-tinted hit-44 !min-h-[36px] shrink-0 !px-3" aria-label="Reise-Menü" @click="menu = true">•••</button>
      </div>

      <!-- Bereiche als Kacheln in zwei Spalten: Heute (laufende Reise), Karte, dann alle übrigen Bereiche -->
      <nav class="mt-5 grid grid-cols-2 gap-2.5" aria-label="Bereiche">
        <RouterLink
          v-if="runningToday"
          :to="{ name: 'trip-today', params: { id } }"
          class="tile col-span-2 active:bg-fill"
          aria-label="Heute. Tagesplan, Wetter und Stopps"
        >
          <span class="tile-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="12" cy="12" r="4" /><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" />
            </svg>
          </span>
          <span>
            <span class="tile-label block">Heute</span>
            <span class="tile-sub block">Tagesplan, Wetter und Stopps</span>
          </span>
        </RouterLink>
        <RouterLink
          v-for="s in OVERVIEW_TILES"
          :key="s.name"
          :to="{ name: s.name, params: { id } }"
          :aria-label="`${s.label}. ${s.name === 'trip-people' && peopleCount ? `${peopleCount} ${peopleCount === 1 ? 'Person' : 'Personen'} · Einladungen` : s.sub}`"
          class="tile h-full active:bg-fill"
        >
          <span class="tile-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
              <path v-for="(d, i) in SECTION_ICONS[s.name]" :key="i" :d="d" />
            </svg>
          </span>
          <span>
            <span class="tile-label block">{{ s.label }}</span>
            <span class="tile-sub block">{{ s.name === 'trip-people' && peopleCount ? `${peopleCount} ${peopleCount === 1 ? 'Person' : 'Personen'} · Einladungen` : s.sub }}</span>
            <span
              v-if="tileStatus(s.name)"
              class="row-sub mt-1 block"
              :style="tileStatus(s.name)!.warn ? { color: 'var(--text-warning)' } : undefined"
            >{{ tileStatus(s.name)!.text }}</span>
          </span>
        </RouterLink>
      </nav>

      <RouterView />
    </template>

    <!-- Menü: Status wechseln, bearbeiten, löschen -->
    <Sheet v-if="menu" title="Reise" @close="menu = false">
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
      <p v-if="statusAction.error.value" class="error-text !mx-0">{{ statusAction.error.value }}</p>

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

    <Sheet v-if="editing" title="Reise bearbeiten" @close="editing = false">
      <form class="mt-2" @submit.prevent="saveEdit()">
        <div class="group">
          <input v-model="form.title" aria-label="Titel" placeholder="Titel" class="field" required />
          <PlaceSearch v-model="form.destination" :located="form.latitude !== null" @pick="pick" />
          <div class="row gap-3">
            <span class="shrink-0">Zeitraum</span>
            <DateRangeField v-model:start="form.startDate" v-model:end="form.endDate" title="Zeitraum" clearable />
          </div>
        </div>
        <PeriodWarning
          :activities="activities"
          :current-start="detail.trip?.startDate"
          :current-end="detail.trip?.endDate"
          :next-start="form.startDate || undefined"
          :next-end="form.endDate || undefined"
        />
        <p v-if="status === 'BOOKED' || status === 'RESERVED'" class="row-sub mt-2 px-1">
          {{ status === 'BOOKED'
            ? 'Der Zeitraum einer gebuchten Reise ist geschützt – Änderungen fragen nach.'
            : 'Der reservierte Zeitraum gilt bei allen Teilnehmern als belegt – Änderungen fragen nach.' }}
        </p>
        <p v-if="edit.error.value" class="error-text !mx-0">{{ edit.error.value }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="edit.pending.value || !form.title.trim()">Sichern</button>
      </form>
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
