<script setup lang="ts">
import { prefetchPackingSuggestions } from '../lib/packingPrefetch';
import RouteLoader from '../components/RouteLoader.vue';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter, RouterLink, RouterView } from 'vue-router';
import { api, type ActivityDto, type TripDto, type TripStatus } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange } from '../lib/format';
import { leavingPeriod } from '../lib/activities';
import {
  STATUS_LABELS, confirmMessage, needsConfirm, nextStatuses, statusActionLabel, statusChipClass,
} from '../lib/tripStatus';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PeriodWarning from '../components/PeriodWarning.vue';
import ReservePeriodSheet from '../components/ReservePeriodSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import type { Place } from '../lib/weather';
import { TRIP_SECTIONS, sectionTitle } from '../lib/tripSections';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const trips = useTripsStore();
const id = computed(() => String(route.params.id));
// Übersicht mit großem Kopf und Bereichsliste; Unterseiten mit kompaktem Kopf (#85)
const pageTitle = computed(() => sectionTitle(route.name));
const peopleCount = computed(() => detail.participants.length);

watch(id, (v) => detail.load(v), { immediate: true });

// Beim Zurückkehren in den Tab neu laden (Änderungen anderer Teilnehmer).
function onVisible() {
  if (document.visibilityState === 'visible') detail.load(id.value);
}
document.addEventListener('visibilitychange', onVisible);
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisible));

useReloadOnSync(() => detail.load(id.value));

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
      v-if="pageTitle && detail.trip"
      class="btn-plain -ml-2 inline-flex max-w-full items-center gap-1"
      @click="router.push({ name: 'trip', params: { id } })"
    >
      <svg width="10" height="17" viewBox="0 0 10 17" fill="none" class="shrink-0" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      <span class="truncate">{{ detail.trip.title }}</span>
    </button>
    <button v-else class="btn-plain -ml-2 inline-flex items-center gap-1" @click="router.push({ name: 'trips' })">
      <svg width="10" height="17" viewBox="0 0 10 17" fill="none" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      Reisen
    </button>

    <p v-if="detail.error" class="error-text">{{ detail.error }}</p>
    <RouteLoader v-else-if="!detail.trip" class="mt-8" />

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
          <p class="mt-1 text-[0.9375rem] text-muted">
            <span v-if="detail.trip.destination">{{ detail.trip.destination }} · </span>
            <span class="num">{{ formatRange(detail.trip.startDate, detail.trip.endDate) }}</span>
          </p>
          <p class="mt-2 flex flex-wrap gap-2">
            <span class="chip" :class="statusChipClass(status)">{{ statusLabel }}</span>
            <span v-if="countdownLabel(detail.trip.startDate, detail.trip.endDate)" class="chip">{{ countdownLabel(detail.trip.startDate, detail.trip.endDate) }}</span>
            <span v-if="detail.myRole === 'VIEWER'" class="chip">Nur ansehen</span>
          </p>
        </div>
        <button v-if="detail.canEdit" class="btn btn-tinted hit-44 !min-h-[36px] shrink-0 !px-3" aria-label="Reise-Menü" @click="menu = true">•••</button>
      </div>

      <!-- Bereiche als Liste mit Drill-down statt acht Segmenten (HIG, #85) -->
      <nav class="mt-5" aria-label="Bereiche">
        <ul class="group">
          <li v-for="s in TRIP_SECTIONS" :key="s.name">
            <RouterLink :to="{ name: s.name, params: { id } }" class="row w-full active:bg-fill">
              <div class="min-w-0 flex-1">
                <p class="font-medium">{{ s.label }}</p>
                <p class="row-sub">{{ s.name === 'trip-people' && peopleCount ? `${peopleCount} ${peopleCount === 1 ? 'Person' : 'Personen'} · Einladungen` : s.sub }}</p>
              </div>
              <svg width="8" height="14" viewBox="0 0 8 14" fill="none" class="shrink-0 text-muted/60" aria-hidden="true">
                <path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
            </RouterLink>
          </li>
        </ul>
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
            <div class="flex min-w-0 flex-1 items-center justify-end gap-2">
              <input v-model="form.startDate" type="date" aria-label="Von" class="num min-w-0 bg-transparent text-[1.0625rem] text-accent outline-none" />
              <span class="text-muted" aria-hidden="true">–</span>
              <input v-model="form.endDate" type="date" aria-label="Bis" :min="form.startDate" class="num min-w-0 bg-transparent text-[1.0625rem] text-accent outline-none" />
            </div>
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
