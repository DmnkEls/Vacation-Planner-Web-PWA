<script setup lang="ts">
// Heute-Modus (#222): was man heute als Nächstes tut. Nächster Stopp groß, Weg per Google Maps zu Fuß, die übrigen
// Stopps des Tages darunter. „Erledigt“ gilt für alle Reisenden gemeinsam (Backend, #222 Teil 2); ohne Verbindung
// bleibt der letzte Stand auf dem Gerät sichtbar. Bildschirm bleibt an, solange die Ansicht offen ist.
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type AccommodationOptionDto, type ActivityDto, type FlightStatusDto, type RouteDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { tripDays } from '../lib/activities';
import { todayIso } from '../lib/format';
import { cruiseDay, shipDayLabel } from '../lib/dayPlace';
import { flightBadge, legLabel, shiftedTime, statusByRoute, wallClock } from '../lib/routes';
import { leaveLabel, navigateUrl, nextStop, nextTarget, readDone, todayStops, walkTo, writeDone } from '../lib/todayMode';
import { usePushHealth } from '../composables/usePushHealth';
import BackLink from '../components/BackLink.vue';
import TodayMap from '../components/TodayMap.vue';

const route = useRoute();
const tripId = String(route.params.id);
const detail = useTripDetailStore();
const activities = ref<ActivityDto[]>([]);
// Strecken und Unterkünfte: der Rückflug steht heute nicht unter Aktivitäten, und die Kreuzfahrt sagt, wo das Schiff liegt
const routes = ref<RouteDto[]>([]);
const stays = ref<AccommodationOptionDto[]>([]);
// Flugstatus: getrennt, damit die Ansicht nie auf den Anbieter wartet; ohne Status bleiben die Zeiten der Strecke.
const flightStatus = ref<Map<string, FlightStatusDto>>(new Map());
const loadError = ref<string | null>(null);
const now = ref(new Date());
const fullscreen = ref(false);
// Hinweis nur, wenn das Gerät angemeldet war und sich nicht von selbst erneuern ließ
const { state: pushState } = usePushHealth();

const days = computed(() => tripDays(detail.trip?.startDate, detail.trip?.endDate));
const today = computed(() => todayIso(now.value));
const onTripDay = computed(() => days.value.includes(today.value));
const doneIds = ref<Set<string>>(new Set());
const stops = computed(() => todayStops(activities.value, today.value, doneIds.value));
/** Strecken, die heute abgehen oder ankommen – je mit Uhrzeit. */
const todayRoutes = computed(() => routes.value
  .filter((r) => r.departureDay === today.value || r.arrivalDay === today.value)
  .map((r) => ({
    id: r.id,
    departs: r.departureDay === today.value,
    time: wallClock(r.departureDay === today.value ? r.departureAt : r.arrivalAt),
    mode: r.mode,
    leg: legLabel(r),
    flight: r.mode === 'FLIGHT' ? r.number ?? null : null,
    badge: (() => { const s = flightStatus.value.get(r.id); return s ? flightBadge(s) : null; })(),
    shifts: (() => {
      const s = flightStatus.value.get(r.id);
      if (!s) return [] as string[];
      return [shiftedTime('Abflug', s.plannedDeparture, s.expectedDeparture), shiftedTime('Ankunft', s.plannedArrival, s.expectedArrival)]
        .filter((x): x is string => x !== null);
    })(),
  })));
/** Wo man heute ist, wenn eine Kreuzfahrt läuft (Hafen oder Seetag); sonst nichts. */
const shipLine = computed(() => {
  const c = cruiseDay(stays.value, today.value);
  return c ? shipDayLabel(c, false) : null;
});
const next = computed(() => nextStop(stops.value));
const nowHm = computed(() => `${String(now.value.getHours()).padStart(2, '0')}:${String(now.value.getMinutes()).padStart(2, '0')}`);
const walkMin = computed(() => {
  const i = next.value ? stops.value.indexOf(next.value) : -1;
  if (!next.value) return 0;
  const prev = i > 0 ? stops.value[i - 1].activity : null;
  const from = prev?.latitude != null && prev.longitude != null ? { lat: prev.latitude, lon: prev.longitude } : null;
  return from ? walkTo(from, { lat: next.value.activity.latitude as number, lon: next.value.activity.longitude as number }) : 0;
});
const target = computed(() => (next.value ? nextTarget(next.value) : null));
const leave = computed(() => (next.value && !target.value?.isStop ? leaveLabel(next.value.activity.startTime, walkMin.value, nowHm.value) : null));

/** Zählt Antipper: Eine Liste, die vor dem letzten Tippen angefragt wurde, darf den neueren Stand nicht überschreiben. */
let toggles = 0;

/** Erledigt je Stopp: nur auf dem Gerät, der Server kennt Stopps nicht. */
function toggleStop(key: string) {
  const s = new Set(doneIds.value);
  if (s.has(key)) s.delete(key); else s.add(key);
  doneIds.value = s;
  writeDone(localStorage, tripId, today.value, s);
}

function markNext() {
  if (target.value?.isStop) toggleStop(target.value.key);
  else if (next.value) void toggleDone(next.value.activity.id);
}

async function toggleDone(id: string) {
  toggles++;
  const before = doneIds.value;
  const s = new Set(before);
  const done = !s.has(id);
  if (done) s.add(id); else s.delete(id);
  doneIds.value = s;
  writeDone(localStorage, tripId, today.value, s);
  try {
    await api.setActivityDone(tripId, id, done);
  } catch {
    // Verbindung weg oder abgelehnt: Anzeige zurücksetzen, damit der Stand stimmt
    doneIds.value = before;
    writeDone(localStorage, tripId, today.value, before);
    loadError.value = 'Erledigt konnte nicht gespeichert werden. Bitte erneut tippen.';
  }
}

async function load() {
  try {
    activities.value = await api.listActivities(tripId);
    routes.value = await api.listRoutes(tripId).catch(() => []);
    stays.value = await api.listAccommodation(tripId).catch(() => []);
    flightStatus.value = statusByRoute(await api.flightStatus(tripId).catch(() => []));
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
  try {
    const asked = toggles;
    const done = await api.doneActivities(tripId);
    if (asked === toggles) {
      // Stopp-Stände (Schlüssel mit „:“) gibt es nur auf dem Gerät und bleiben erhalten
      doneIds.value = new Set([...done, ...[...doneIds.value].filter((k) => k.includes(':'))]);
      writeDone(localStorage, tripId, today.value, doneIds.value);
    }
  } catch {
    // ohne Verbindung bleibt der Stand vom Gerät (readDone beim Start)
  }
}

// Bildschirm anlassen: Wake Lock, wo verfügbar (Chrome, Safari ab iOS 16.4). Wird beim Verlassen freigegeben.
let wake: { release: () => Promise<void> } | null = null;
async function keepAwake() {
  try {
    wake = await (navigator as Navigator & { wakeLock?: { request: (t: 'screen') => Promise<{ release: () => Promise<void> }> } })
      .wakeLock?.request('screen') ?? null;
  } catch {
    wake = null;
  }
}
async function toggleFullscreen() {
  try {
    if (!document.fullscreenElement) await document.documentElement.requestFullscreen?.();
    else await document.exitFullscreen?.();
  } catch {
    // Vollbild nicht verfügbar (z. B. iPhone): dann bleibt die Ansicht im Fenster
  }
}
function onFullscreenChange() {
  fullscreen.value = !!document.fullscreenElement;
}

let clock: ReturnType<typeof setInterval> | undefined;
onMounted(async () => {
  doneIds.value = readDone(localStorage, tripId, todayIso());
  await load();
  void keepAwake();
  clock = setInterval(() => { now.value = new Date(); }, 30_000);
  document.addEventListener('fullscreenchange', onFullscreenChange);
});
onUnmounted(() => {
  if (clock) clearInterval(clock);
  document.removeEventListener('fullscreenchange', onFullscreenChange);
  void wake?.release();
  if (document.fullscreenElement) void document.exitFullscreen?.();
});
</script>

<template>
  <div class="mx-auto max-w-[480px] pb-8">
    <div class="page-head">
      <BackLink :to="{ name: 'trip', params: { id: tripId } }" :label="detail.trip?.title ?? 'Reise'" />
      <div class="min-w-0 flex-1">
        <p class="row-sub truncate">{{ detail.trip?.title }}</p>
        <h1 class="text-[1.125rem] font-medium leading-tight">Heute, {{ new Intl.DateTimeFormat('de-DE', { weekday: 'short', day: 'numeric', month: 'short' }).format(now) }}</h1>
      </div>
      <div class="flex shrink-0 gap-2">
        <button type="button" class="chip-btn" :aria-pressed="fullscreen" @click="toggleFullscreen">{{ fullscreen ? 'Vollbild beenden' : 'Vollbild' }}</button>
        <RouterLink :to="{ name: 'trip-map' }" class="chip-btn">Karte</RouterLink>
      </div>
    </div>

    <div v-if="pushState === 'lost'" class="card mt-4 flex items-center gap-3 p-4" role="status">
      <div class="min-w-0 flex-1">
        <p class="font-medium" style="color: var(--text-warning)">Dieses Gerät bekommt keine Meldungen</p>
        <p class="row-sub">Flugänderungen kommen hier nicht an.</p>
      </div>
      <RouterLink :to="{ name: 'notifications' }" class="btn-plain shrink-0">Anmelden</RouterLink>
    </div>

    <p v-if="loadError" class="error-text mt-3">{{ loadError }}</p>
    <p v-else-if="!onTripDay" class="row-sub mt-4 px-1">Heute ist kein Reisetag. Die Ansicht zeigt den Tag, sobald er da ist.</p>
    <section v-if="onTripDay && (shipLine || todayRoutes.length)" class="card mt-4 p-4" aria-label="Unterwegs heute">
      <p v-if="shipLine" class="text-[1.0625rem] font-medium">{{ shipLine }}</p>
      <ul v-if="todayRoutes.length" class="mt-2 grid gap-2">
        <li v-for="r in todayRoutes" :key="r.id" class="row-sub">
          <span class="block">{{ r.departs ? 'Abfahrt' : 'Ankunft' }} {{ r.time }} · {{ r.leg }}</span>
          <span v-if="r.badge" class="mt-1 block font-medium" :style="r.badge.tone === 'warn' ? { color: 'var(--text-warning)' } : undefined">{{ r.flight ? `Flug ${r.flight} · ` : '' }}{{ r.badge.label }}</span>
          <span v-for="line in r.shifts" :key="line" class="block">{{ line }}</span>
        </li>
      </ul>
    </section>
    <p v-else-if="onTripDay && !stops.length" class="row-sub mt-4 px-1">Heute steht noch nichts mit Ort im Plan.</p>

    <section v-if="next" class="card mt-4 p-4" aria-live="polite" aria-label="Nächster Stopp">
      <p class="row-sub uppercase tracking-wide">Als Nächstes</p>
      <p v-if="leave" class="mt-1 text-[0.8125rem] text-accent">{{ leave }}</p>
      <p v-if="target?.isStop" class="row-sub">Stopp der Tour „{{ next.activity.title }}“</p>
      <p class="mt-1 text-[1.25rem] font-semibold">{{ target?.isStop ? target.name : next.activity.title }}</p>
      <p class="row-sub">
        {{ next.activity.startTime ? next.activity.startTime.slice(0, 5) + ' · ' : '' }}{{ next.activity.placeName ?? '' }}
        <span v-if="walkMin && !target?.isStop"> · ca. {{ walkMin }} Min. zu Fuß</span>
      </p>
      <div class="mt-3 grid grid-cols-2 gap-2">
        <a :href="target ? navigateUrl({ lat: target.lat, lon: target.lon }) : '#'" target="_blank" rel="noopener noreferrer" class="btn btn-primary text-center">Navigation</a>
        <button type="button" class="btn btn-tinted" @click="markNext">{{ target?.isStop ? 'Stopp erledigt' : 'Erledigt' }}</button>
      </div>
    </section>
    <p v-else-if="stops.length" class="card mt-4 p-4 font-medium">Alles für heute erledigt.</p>

    <TodayMap v-if="stops.length" :stops="stops" />

    <ol v-if="stops.length" class="group mt-4">
      <li v-for="s in stops" :key="s.activity.id">
        <button type="button" class="row w-full text-left" :class="{ 'opacity-60': s.done }" @click="toggleDone(s.activity.id)">
          <span class="num w-14 shrink-0 font-semibold">{{ s.activity.startTime ? s.activity.startTime.slice(0, 5) : '–' }}</span>
          <span class="min-w-0 flex-1" :class="{ 'line-through': s.done }">
            <span class="block font-medium">{{ s.activity.title }}</span>
            <span v-if="s.activity.placeName" class="row-sub block">{{ s.activity.placeName }}</span>
            <span v-for="t in s.tourStops" :key="t.key" class="row-sub block" :class="{ 'line-through': t.done }">
              {{ t.name }}{{ t.time ? ` · ${t.time}` : '' }}{{ t.done ? ' ✓' : '' }}
            </span>
          </span>
          <span class="row-sub" aria-hidden="true">{{ s.done ? '✓' : '' }}</span>
        </button>
      </li>
    </ol>
  </div>
</template>
