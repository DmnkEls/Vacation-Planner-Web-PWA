<script setup lang="ts">
// Reisekarte (#137): eingeplante Orte (Farbe = Tag, Zahl = Reihenfolge), Unterkünfte, Ankunft/Abflug und – auf
// Wunsch – Ideen aus „Ideen rund um …“. Für die ganze Reise oder einen Tag; je Tag Wege als Luftlinie mit grober
// Gehzeit, „kürzer sortieren“ und Navigation in Google Maps. Die Karte (MapLibre, Kacheln von OpenFreeMap) lädt
// erst auf dieser Seite.
import 'maplibre-gl/dist/maplibre-gl.css';
import '../map.css';
import { computed, nextTick, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import type { Map as MapLibreMap, Marker } from 'maplibre-gl';
import { api, type AccommodationOptionDto, type ActivityDto, type RestaurantItemDto, type RouteDto, type SightItemDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { checkedActivity, tripDays } from '../lib/activities';
import { anchorsOn } from '../lib/dayAnchors';
import { WEEKDAYS_SHORT } from '../lib/calendar';
import { parseIsoDate } from '../lib/format';
import { defaultSightFilter, sightActivity, sightQuery } from '../lib/sights';
import { restaurantActivity, restaurantQuery } from '../lib/restaurants';
import { useDriving } from '../lib/useDriving';
import { useWide } from '../lib/useWide';
import { useFillHeight } from '../lib/useFillHeight';
import {
  arrivalLabel, arrivalOn, bounds, carLines, cruiseRoutes, tourLines, dayColor, googleMapsUrl, ideaPoints, LONG_LEG_M, legLabel, movedActivity, shorterOrder,
  routeWithPortStart, stopLabel, totalM, tripPoints, type MapPoint,
} from '../lib/tripMap';

const route = useRoute();
const tripId = String(route.params.id);
const detail = useTripDetailStore();
const act = useAction();
/** Am Computer füllt die Karte die Breite neben der Seitenleiste; Route und Details liegen als Feld links darüber. */
const wide = useWide();

const activities = ref<ActivityDto[]>([]);
const stays = ref<AccommodationOptionDto[]>([]);
const routes = ref<RouteDto[]>([]);
const sights = ref<SightItemDto[]>([]);
const restaurants = ref<RestaurantItemDto[]>([]);
const loadError = ref<string | null>(null);
const ideasState = ref<'off' | 'loading' | 'on' | 'failed'>('off');
const group = ref<'all' | 'food' | 'see'>('all');
const filterOpen = ref(false);
const GROUP_LABELS: Record<'food' | 'see', string> = { food: 'Essen', see: 'Erleben' };
const IDEAS_LABELS = { off: 'Ideen zeigen', failed: 'Ideen zeigen', loading: 'Ideen laden …', on: 'Ideen ausblenden' };
const day = ref<string | null>(null);
const selectedKey = ref<string | null>(null);
const planDay = ref('');
const planTime = ref('');

const days = computed(() => tripDays(detail.trip?.startDate, detail.trip?.endDate));
/** Heute nach Gerätezeit (Kalendertag, ohne Zeitzonenverschiebung). */
const todayIso = (() => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, '0')}-${String(n.getDate()).padStart(2, '0')}`;
})();
const currency = computed(() => detail.trip?.currency ?? 'EUR');
// Straßenverlauf der Autofahrten (#78); bis er da ist oder ohne Dienst bleibt die gestrichelte Luftlinie.
const driving = useDriving(routes);
watch(driving, () => draw(false));
const planned = computed(() => tripPoints(activities.value, stays.value, routes.value));
/** Orte, um die Ideen gesucht werden: die Unterkunft des gewählten Tages, sonst alle Unterkünfte. */
const anchors = computed(() => anchorsOn(stays.value, day.value));
const ideas = computed(() => (ideasState.value === 'on' ? ideaPoints(sights.value, restaurants.value, planned.value) : []));
const visible = computed(() => [...planned.value, ...ideas.value].filter((p) => {
  if (group.value !== 'all' && p.kind !== 'stay' && p.kind !== 'route' && p.group !== group.value) return false;
  if (day.value && (p.kind === 'activity' || p.kind === 'stop') && p.day !== day.value) return false;
  return true;
}));
const selected = computed(() => visible.value.find((p) => p.key === selectedKey.value) ?? null);
const daysWithPlaces = computed(() => days.value.filter((d) => planned.value.some((p) => p.day === d)));

/** Aktivitäten des gewählten Tages in Reihenfolge des Tagesplans. */
const activityStops = computed(() => (day.value ? planned.value.filter((p) => p.kind === 'activity' && p.day === day.value) : []));
/** Anreise an diesem Tag: Ankunftsort und Unterkunft stehen vor den Aktivitäten (leer, wenn keine Ankunft). */
const arrival = computed(() => (day.value ? arrivalOn(day.value, planned.value, routes.value, stays.value) : { arrival: null, stay: null }));
const dayIndex = computed(() => (day.value ? days.value.indexOf(day.value) : -1));
const dayPickerOpen = ref(false);
function pickDay(d: string | null) {
  day.value = d;
  dayPickerOpen.value = false;
}
/** Ein Tag vor oder zurück, ohne seitwärts zu scrollen. */
function stepDay(delta: number) {
  const i = dayIndex.value + delta;
  if (i >= 0 && i < days.value.length) day.value = days.value[i];
}

/** Stopps des gewählten Tages: Anreise, dann die Aktivitäten. */
const dayStops = computed<MapPoint[]>(() => [arrival.value.arrival, arrival.value.stay, ...activityStops.value].filter((p): p is MapPoint => p != null));
/** Gehweg-Stopps: ohne Ankunftsort, denn vom Flughafen geht niemand zu Fuß. */
const walkStops = computed(() => dayStops.value.filter((p) => p.kind !== 'route'));
/** Eine Anreise zählt als Luftlinie, die Gehzeit gilt nur für die Wege zwischen den Stopps. */
const legs = computed(() => dayStops.value.slice(1).map((p, i) => ({
  from: dayStops.value[i], to: p, m: distance(dayStops.value[i], p), arrival: dayStops.value[i].kind === 'route',
})));
const dayTotal = computed(() => totalM(walkStops.value));
/** Geschätzte Gehstrecke: Luftlinie × 1,3 (Straßen), Schritte zu 0,75 m. Nur grob, für Zahlen zum Mitvergleichen. */
const WALK_FACTOR = 1.3;
const STEP_M = 0.75;
const walkTotal = computed(() => {
  const perDay = days.value.map((d) => {
    const stops = planned.value.filter((p) => p.kind === 'activity' && p.day === d);
    return { day: d, m: totalM(stops) * WALK_FACTOR };
  }).filter((x) => x.m > 0);
  const m = perDay.reduce((sum, x) => sum + x.m, 0);
  return { perDay, m, steps: Math.round(m / STEP_M) };
});
const dayWalk = computed(() => {
  const d = walkTotal.value.perDay.find((x) => x.day === day.value);
  return d ? { m: d.m, steps: Math.round(d.m / STEP_M) } : null;
});
/** Hinweise zur ganzen Karte: am Computer unter den Knöpfen, am Handy im Blatt über der Karte. */
const notes = computed(() => {
  const out: string[] = [];
  if (loadError.value) return out;
  if (!anchors.value.length && stays.value.length) {
    out.push(day.value ? 'Für diesen Tag ist keine Unterkunft eingetragen. Ideen gibt es, sobald du dort übernachtest.' : 'Noch keine Unterkunft mit Ort eingetragen.');
  }
  if (ideasState.value === 'failed') out.push('Ideen ließen sich gerade nicht laden – OpenStreetMap ist oft ausgelastet. Später noch einmal tippen.');
  // Am Handy steht der Fußweg nur beim gewählten Tag, sonst verdeckte er die Karte
  if (walkTotal.value.m > 0 && wide.value) out.push(`Gesamte Reise, zu Fuß geplant: ca. ${kmText(walkTotal.value.m)} · ca. ${walkTotal.value.steps.toLocaleString('de-DE')} Schritte (geschätzt)`);
  if (!daysWithPlaces.value.length && ideasState.value !== 'on') {
    out.push('Noch nichts mit Ort eingeplant. Tippe „Ideen zeigen“, um Vorschläge in der Nähe zu sehen, oder trag bei einer Aktivität einen Ort ein.');
  }
  return out;
});
function kmText(m: number) {
  return `${(m / 1000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} km`;
}
const mapsUrl = computed(() => googleMapsUrl(walkStops.value));
/** Kürzer sortieren betrifft nur Einträge ohne Uhrzeit – feste Termine bleiben, wo sie sind. */
const reorder = computed(() => {
  const stops = activityStops.value;
  const timed = stops.filter((p) => p.activity?.startTime);
  const loose = stops.filter((p) => !p.activity?.startTime);
  if (loose.length < 3) return null;
  const start = timed.length ? timed[timed.length - 1] : null;
  const better = shorterOrder(start, loose);
  const saved = totalM([...(start ? [start] : []), ...loose]) - totalM([...(start ? [start] : []), ...better]);
  return saved > 200 ? { ids: [...timed, ...better].map((p) => p.activity!.id), saved } : null;
});

function distance(a: MapPoint, b: MapPoint) {
  return totalM([a, b]);
}

function dayLabel(iso: string) {
  const d = parseIsoDate(iso);
  return `${WEEKDAYS_SHORT[(d.getDay() + 6) % 7]} ${d.getDate()}.`;
}

async function load() {
  try {
    const [a, s, r] = await Promise.all([api.listActivities(tripId), api.listAccommodation(tripId), api.listRoutes(tripId)]);
    activities.value = a;
    stays.value = s;
    routes.value = r;
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}

/** Ideen rund um die Unterkünfte (des Tages). Das Backend lädt sie im Hintergrund, deshalb ein paar Mal nachfragen.
 *  Ältere Ladevorgänge, die nach einem Tageswechsel noch laufen, dürfen die Anzeige nicht mehr füllen. */
let ideasRun = 0;
async function loadIdeas() {
  const list = anchors.value;
  const run = ++ideasRun;
  if (!list.length) {
    ideasState.value = 'off';
    return;
  }
  ideasState.value = 'loading';
  const pending = new Set(list.map((a) => a.id));
  const sightById = new Map<string, SightItemDto>();
  const restaurantById = new Map<string, RestaurantItemDto>();
  for (let attempt = 0; attempt < 8 && pending.size; attempt++) {
    await Promise.all(list.filter((a) => pending.has(a.id)).map(async (a) => {
      try {
        const [sr, rr] = await Promise.all([
          api.findSights(sightQuery(a.lat, a.lon, defaultSightFilter())),
          api.findRestaurants(restaurantQuery(a.lat, a.lon, { radius: 1000, cuisine: null, openOnly: false })),
        ]);
        if (run !== ideasRun) return;
        sr.items.forEach((x) => sightById.set(x.id, x));
        rr.items.forEach((x) => restaurantById.set(x.id, x));
        sights.value = [...sightById.values()];
        restaurants.value = [...restaurantById.values()];
        if (sr.status === 'ready' && rr.status === 'ready') pending.delete(a.id);
      } catch {
        // Overpass überlastet – kurz warten und noch einmal
      }
    }));
    if (run !== ideasRun) return;
    if (pending.size) await new Promise((ok) => setTimeout(ok, 6000));
  }
  if (run !== ideasRun) return;
  ideasState.value = sights.value.length || restaurants.value.length ? 'on' : 'failed';
}

function toggleIdeas() {
  if (ideasState.value === 'on' || ideasState.value === 'failed') {
    ideasRun++;
    ideasState.value = 'off';
  } else if (ideasState.value !== 'loading') {
    void loadIdeas();
  }
}

function select(p: MapPoint) {
  selectedKey.value = p.key;
  sheetOpen.value = true;
  planDay.value = day.value ?? p.day ?? days.value[0] ?? '';
  planTime.value = '';
}

const plan = () => act.run(async () => {
  const p = selected.value;
  if (!p?.idea || !planDay.value) return;
  const form = p.idea.source === 'sight'
    ? sightActivity(p.idea.sight!, planDay.value, planTime.value, currency.value)
    : restaurantActivity(p.idea.restaurant!, planDay.value, planTime.value, currency.value);
  const created = await api.addActivity(tripId, checkedActivity(form, currency.value));
  await load();
  selectedKey.value = `a:${created.id}`;
});

const moveTo = () => act.run(async () => {
  const a = selected.value?.activity;
  if (!a || !planDay.value || planDay.value === a.date) return;
  await api.updateActivity(tripId, a.id, movedActivity(a, planDay.value));
  await load();
});

const applyOrder = () => act.run(async () => {
  if (!day.value || !reorder.value) return;
  await api.orderActivities(tripId, day.value, reorder.value.ids);
  await load();
});

// ---- Karte ----
const container = ref<HTMLDivElement | null>(null);
const map = shallowRef<MapLibreMap | null>(null);
const mapError = ref<string | null>(null);
let markers: Marker[] = [];
let maplibre: typeof import('maplibre-gl') | null = null;
const dark = typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches;

async function initMap() {
  if (!container.value) return;
  try {
    maplibre = await import('maplibre-gl');
    const t = detail.trip;
    const m = new maplibre.Map({
      container: container.value,
      style: `https://tiles.openfreemap.org/styles/${dark ? 'dark' : 'liberty'}`,
      center: [t?.longitude ?? 10, t?.latitude ?? 50],
      zoom: t?.latitude != null ? 11 : 3,
      attributionControl: { compact: true },
    });
    m.addControl(new maplibre.NavigationControl({ showCompass: false }), 'bottom-right');
    m.on('load', () => {
      m.addSource('legs', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
      m.addLayer({
        id: 'legs', type: 'line', source: 'legs',
        paint: { 'line-color': ['get', 'color'], 'line-width': 3 },
        layout: { 'line-cap': 'round' },
      });
      // Anreise (Ankunftsort → erste Station) gestrichelt und grau, damit sie vom Tagesplan absticht
      m.addSource('arrival', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
      m.addLayer({
        id: 'arrival', type: 'line', source: 'arrival',
        paint: { 'line-color': '#8e8e93', 'line-width': 2.5, 'line-dasharray': [2, 2] },
        layout: { 'line-cap': 'round' },
      });
      m.addSource('roads', { type: 'geojson', data: { type: 'FeatureCollection', features: [] }, attribution: 'Routen: OSRM, Valhalla (FOSSGIS)' });
      m.addLayer({
        id: 'roads', type: 'line', source: 'roads',
        paint: { 'line-color': '#0071e3', 'line-width': 4, 'line-opacity': 0.8 },
        layout: { 'line-cap': 'round', 'line-join': 'round' },
      });
      m.addSource('tours', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
      m.addLayer({
        id: 'tours', type: 'line', source: 'tours',
        paint: { 'line-color': '#4da3ff', 'line-width': 2.5, 'line-dasharray': [2, 2] },
        layout: { 'line-cap': 'round' },
      });
      map.value = m;
      draw(true);
    });
  } catch (e) {
    mapError.value = 'Die Karte ließ sich nicht laden.';
    console.warn('Karte', e);
  }
}

function markerElement(p: MapPoint): HTMLElement {
  const el = document.createElement('button');
  el.type = 'button';
  el.className = `map-pin map-pin-${p.kind}${p.day === todayIso ? ' map-pin-today' : ''}`;
  // Die Nummer steht sichtbar im Pin und gehört deshalb zum Namen
  el.setAttribute('aria-label', `${p.kind === 'activity' && p.order ? `${p.order}: ` : ''}${p.title}${p.day ? `, ${dayLabel(p.day)}` : ''}${p.kind === 'idea' ? ', Idee' : ''}`);
  if (p.kind === 'activity') {
    el.style.background = dayColor(days.value, p.day);
    el.textContent = String(p.order ?? '');
  } else if (p.kind === 'stay') {
    el.textContent = '⌂';
  } else if (p.kind === 'route') {
    el.textContent = p.car ? '🚗' : '✈';
  } else if (p.kind === 'stop') {
    el.className += ' map-pin-stop';
    el.style.background = dayColor(days.value, p.day);
  } else if (p.kind === 'port') {
    el.className += ' map-pin-port';
    el.textContent = '⚓';
  }
  if (p.key === selectedKey.value) el.classList.add('map-pin-selected');
  el.addEventListener('click', (ev) => {
    ev.stopPropagation();
    select(p);
  });
  return el;
}

function draw(fit = false) {
  const m = map.value;
  if (!m || !maplibre) return;
  markers.forEach((mk) => mk.remove());
  markers = visible.value.map((p) => new maplibre!.Marker({ element: markerElement(p) }).setLngLat([p.lon, p.lat]).addTo(m));
  const byDay = new Map<string, MapPoint[]>();
  if (day.value) {
    // Tagesroute: Unterkunft und Aktivitäten; die Anreise zeichnet die Linie darunter
    byDay.set(day.value, walkStops.value.filter((p) => p.kind === 'stay' || group.value === 'all' || p.group === group.value));
  } else {
    for (const p of planned.value) {
      if (p.kind !== 'activity' || !p.day) continue;
      if (group.value !== 'all' && p.group !== group.value) continue;
      byDay.set(p.day, [...(byDay.get(p.day) ?? []), p]);
    }
  }
  const features = [...byDay.entries()].filter(([, ps]) => ps.length > 1).map(([d, ps]) => ({
    type: 'Feature' as const,
    properties: { color: dayColor(days.value, d) },
    geometry: { type: 'LineString' as const, coordinates: ps.map((p) => [p.lon, p.lat]) },
  }));
  (m.getSource('legs') as import('maplibre-gl').GeoJSONSource | undefined)?.setData({ type: 'FeatureCollection', features });
  const first = dayStops.value[0];
  const second = dayStops.value[1];
  const arrivalLine = first?.kind === 'route' && second ? [first, second] : [];
  // Gesamtkarte: die Schiffsroute durch die Häfen, gestrichelt. Die Tagesroute bleibt ohne Häfen.
  const shipLines = day.value ? [] : cruiseRoutes(stays.value);
  // Autofahrten: Straßenverlauf durchgezogen; ohne Route gestrichelt, wie die Ankunftslinie
  const cars = carLines(routes.value, day.value, driving.value);
  const carRoutes = cars.filter((c) => !c.road).map((c) => c.line);
  (m.getSource('roads') as import('maplibre-gl').GeoJSONSource | undefined)?.setData({
    type: 'FeatureCollection',
    features: cars.filter((c) => c.road).map((c) => ({
      type: 'Feature' as const, properties: {}, geometry: { type: 'LineString' as const, coordinates: c.line.map((p) => [p.lon, p.lat]) },
    })),
  });
  (m.getSource('arrival') as import('maplibre-gl').GeoJSONSource | undefined)?.setData({
    type: 'FeatureCollection',
    features: [
      ...(arrivalLine.length ? [{ type: 'Feature' as const, properties: {}, geometry: { type: 'LineString' as const, coordinates: arrivalLine.map((p) => [p.lon, p.lat]) } }] : []),
      ...shipLines.map((line) => ({ type: 'Feature' as const, properties: {}, geometry: { type: 'LineString' as const, coordinates: line.map((p) => [p.lon, p.lat]) } })),
      ...carRoutes.map((line) => ({ type: 'Feature' as const, properties: {}, geometry: { type: 'LineString' as const, coordinates: line.map((p) => [p.lon, p.lat]) } })),
    ],
  });
  // Tour: Start, Stopps und Endpunkt gestrichelt in Blau verbunden
  (m.getSource('tours') as import('maplibre-gl').GeoJSONSource | undefined)?.setData({
    type: 'FeatureCollection',
    features: tourLines(activities.value, day.value).map((line) => ({
      type: 'Feature' as const, properties: {}, geometry: { type: 'LineString' as const, coordinates: line.map((p) => [p.lon, p.lat]) },
    })),
  });
  if (fit) {
    const target = day.value ? dayStops.value : visible.value.filter((p) => p.kind !== 'route');
    const b = bounds(target.length ? target : visible.value);
    const left = wide.value && day.value ? PANEL_PX + 60 : 48; // Platz für das Feld mit der Route
    if (b) m.fitBounds(b, { padding: { top: 48, right: 48, bottom: 48 + sheetHeight.value, left }, maxZoom: 15, duration: 0 });
  }
}

watch([visible, selectedKey], () => draw(false));
// nach dem Rendern: Erst dann steht die Höhe des Blatts fest, das unten Platz wegnimmt
watch([day, group], () => { measureSheet(); draw(true); }, { flush: 'post' });
watch(() => ideasState.value, (s) => { if (s === 'on') draw(false); });
// Anderer Tag, andere Unterkunft: die Ideen gehören zum neuen Ort, also neu holen (wenn sie offen sind).
watch(() => day.value, () => {
  if (ideasState.value === 'off') return;
  ideasRun++;
  sights.value = [];
  restaurants.value = [];
  void loadIdeas();
});

// ---- Höhe: Die Karte füllt den Platz, der auf dem Bildschirm übrig bleibt (lib/useFillHeight) ----
const PANEL_PX = 360;
// Route und Details liegen als Blatt über der Karte. „Vollbild“ legt die Karte über die ganze Seite.
const mapBig = ref(false);
const sheetOpen = ref(true);
// Höhe des Blatts am Handy: Zoom-Knöpfe, Quellenhinweis und der Ausschnitt der Karte rücken um sie nach oben (map.css)
const sheet = ref<HTMLDivElement | null>(null);
const sheetHeight = ref(0);
const measureSheet = () => { sheetHeight.value = !wide.value && sheet.value ? sheet.value.offsetHeight : 0; };
let sheetObserver: ResizeObserver | null = null;
watch(sheet, (el) => {
  sheetObserver?.disconnect();
  measureSheet();
  if (!el || typeof ResizeObserver === 'undefined') return;
  sheetObserver = new ResizeObserver(measureSheet);
  sheetObserver.observe(el);
}, { flush: 'post' });
watch(wide, measureSheet, { flush: 'post' });
onUnmounted(() => sheetObserver?.disconnect());
const fitMap = useFillHeight(container, { min: 260, full: mapBig, onChange: () => map.value?.resize() });

onMounted(async () => {
  await load();
  await nextTick();
  fitMap();
  await initMap();
});
onUnmounted(() => {
  markers.forEach((mk) => mk.remove());
  map.value?.remove();
});
</script>

<template>
  <div>
    <!-- Am Handy steht der Filter neben dem Titel (TripLayout) -->
    <Teleport v-if="!wide" defer to="#trip-head-actions">
      <button
        type="button" class="btn-round" :class="{ '!bg-[var(--c-accent-fill)] !text-white': group !== 'all' }" :aria-expanded="filterOpen" aria-controls="map-filter"
        :aria-label="group === 'all' ? 'Filter' : `Filter: ${GROUP_LABELS[group]}`" @click="filterOpen = !filterOpen"
      >
        <svg width="20" height="16" viewBox="0 0 20 16" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M2 3h16M5 8h10M8 13h4" /></svg>
      </button>
    </Teleport>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <!-- Am Computer eine Zeile, Hinweise rücken darunter; am Handy liegen die Knöpfe auf der Karte -->
    <div class="mt-1 lg:mt-3 lg:flex lg:flex-wrap lg:items-center lg:gap-x-3">
      <template v-if="wide">
        <div class="flex flex-wrap gap-2">
          <button
            type="button" class="chip-btn" :class="{ active: ideasState === 'on' }" :aria-pressed="ideasState === 'on'"
            :disabled="!anchors.length" @click="toggleIdeas"
          >{{ IDEAS_LABELS[ideasState] }}</button>
          <button
            type="button" class="chip-btn" :aria-expanded="filterOpen || group !== 'all'" aria-controls="map-filter"
            @click="filterOpen = !filterOpen"
          >{{ group === 'all' ? 'Filter' : `Filter: ${GROUP_LABELS[group]}` }}</button>
        </div>
        <p v-for="n in notes" :key="n" class="row-sub order-last mt-2 px-1">{{ n }}</p>
      </template>
      <div v-if="filterOpen || (wide && group !== 'all')" id="map-filter" class="mb-2 flex flex-wrap gap-2 lg:mb-0" role="group" aria-label="Was zeigen">
        <button v-for="(label, g) in { all: 'Alle', ...GROUP_LABELS }" :key="g" type="button" class="chip-btn" :class="{ active: group === g }" :aria-pressed="group === g" @click="group = g">{{ label }}</button>
      </div>
      <!-- Tagwahl (Option A): eine Zeile mit ‹ und ›; ein Tipp auf den Tagesnamen öffnet das Raster -->
      <div class="relative lg:ml-auto lg:w-80" role="group" aria-label="Tag wählen">
        <div class="flex items-center gap-1 rounded-[14px] bg-fill p-1">
          <button type="button" class="chip-btn" aria-label="Vorheriger Tag" :disabled="!day || dayIndex <= 0" @click="stepDay(-1)">‹</button>
          <button
            type="button" class="flex min-w-0 flex-1 items-center justify-center gap-2 py-2 font-semibold" :aria-expanded="dayPickerOpen"
            aria-controls="tagwahl-raster" @click="dayPickerOpen = !dayPickerOpen"
          >
            <span v-if="day" class="inline-block h-2.5 w-2.5 shrink-0 rounded-full" :style="{ background: dayColor(days, day) }" aria-hidden="true" />
            <span class="truncate">{{ day ? dayLabel(day) : 'Alle Tage' }}</span>
            <span v-if="day === todayIso" class="sr-only"> (heute)</span>
            <span aria-hidden="true" class="text-[var(--color-muted)]">{{ dayPickerOpen ? '▴' : '▾' }}</span>
          </button>
          <button type="button" class="chip-btn" aria-label="Nächster Tag" :disabled="!day || dayIndex >= days.length - 1" @click="stepDay(1)">›</button>
        </div>
        <div v-if="dayPickerOpen" id="tagwahl-raster" class="mt-2 grid grid-cols-4 gap-2 lg:absolute lg:inset-x-0 lg:top-full lg:z-20 lg:rounded-[14px] lg:bg-surface lg:p-3 lg:shadow-xl">
          <button type="button" class="chip-btn col-span-4 justify-center" :class="{ active: day === null }" :aria-pressed="day === null" @click="pickDay(null)">Alle Tage</button>
          <button
            v-for="d in days" :key="d" type="button" class="chip-btn flex flex-col items-center justify-center py-1.5 leading-tight"
            :class="{ active: day === d, 'ring-2 ring-accent ring-offset-2 ring-offset-bg': d === todayIso && day !== d, 'opacity-50': !daysWithPlaces.includes(d) }"
            :aria-pressed="day === d" @click="pickDay(d)"
          >
            <span class="inline-block h-2 w-2 rounded-full" :style="{ background: dayColor(days, d) }" aria-hidden="true" />
            {{ dayLabel(d) }}<span v-if="!daysWithPlaces.includes(d)" class="sr-only"> (noch nichts mit Ort)</span>
          </button>
        </div>
      </div>
    </div>

    <div
      class="overflow-hidden"
      :class="mapBig ? 'fixed inset-0 z-50 bg-bg' : 'relative mt-2 rounded-[var(--radius-card)] lg:mt-3'" :style="{ '--map-sheet': `${sheetHeight}px` }"
    >
      <div ref="container" class="w-full bg-fill" role="region" aria-label="Karte der Reise" />
      <p v-if="mapError" class="error-text absolute inset-x-0 top-1/2 text-center">{{ mapError }}</p>
      <button
        v-if="!wide" type="button" class="chip-btn absolute left-2 top-2 z-[1]" :class="{ active: ideasState === 'on' }" :aria-pressed="ideasState === 'on'"
        :disabled="!anchors.length" @click="toggleIdeas"
      >{{ IDEAS_LABELS[ideasState] }}</button>
      <button type="button" class="chip-btn absolute right-2 top-2 z-[1]" :aria-pressed="mapBig" :aria-label="mapBig ? 'Vollbild beenden' : 'Karte auf Vollbild'" @click="mapBig = !mapBig">
        {{ mapBig ? 'Verkleinern' : 'Vollbild' }}
      </button>
      <div
        v-if="selected || day || (!wide && notes.length)" ref="sheet"
        class="card absolute overflow-y-auto"
        :class="wide ? 'left-3 top-3 max-h-[calc(100%-1.5rem)] shadow-xl' : 'inset-x-0 bottom-0 max-h-[40%] rounded-b-none'" :style="wide ? { width: `${PANEL_PX}px` } : undefined"
      >
        <button
          v-if="!wide" type="button" class="flex w-full justify-center py-2" :aria-expanded="sheetOpen"
          :aria-label="sheetOpen ? 'Liste einklappen' : 'Liste ausklappen'" @click="sheetOpen = !sheetOpen"
        >
          <span class="h-1 w-10 rounded-full bg-fill" aria-hidden="true" />
        </button>
        <div v-show="sheetOpen || wide" class="px-3 lg:-mt-3" :class="mapBig && !wide ? 'pb-[calc(0.75rem+var(--safe-bottom))]' : 'pb-3'">
          <template v-if="!wide"><p v-for="n in notes" :key="n" class="row-sub mb-1 px-1">{{ n }}</p></template>
    <!-- Ausgewählter Punkt -->
    <section v-if="selected" class="card mt-4 p-4" aria-live="polite" aria-label="Ausgewählter Ort">
      <div class="flex items-start gap-3">
        <div class="min-w-0 flex-1">
          <p class="row-sub uppercase tracking-wide">
            {{ selected.kind === 'idea' ? 'Idee' : selected.kind === 'stop' ? 'Tour-Stopp' : selected.kind === 'stay' ? 'Unterkunft' : selected.kind === 'route' ? 'Strecke' : selected.day ? dayLabel(selected.day) : '' }}
          </p>
          <p class="text-[1.0625rem] font-semibold">{{ selected.title }}</p>
          <p v-if="selected.subtitle" class="row-sub">{{ selected.subtitle }}</p>
        </div>
        <button type="button" class="btn-plain shrink-0" aria-label="Auswahl schließen" @click="selectedKey = null">✕</button>
      </div>

      <form v-if="detail.canEdit && (selected.kind === 'idea' || selected.kind === 'activity') && days.length" class="mt-3 grid gap-2" @submit.prevent="selected.kind === 'idea' ? plan() : moveTo()">
        <div class="flex gap-2">
          <label class="flex-1">
            <span class="row-sub mb-1 block">{{ selected.kind === 'idea' ? 'Einplanen am' : 'Tag' }}</span>
            <select v-model="planDay" class="field">
              <option v-for="d in days" :key="d" :value="d">{{ dayLabel(d) }}</option>
            </select>
          </label>
          <label v-if="selected.kind === 'idea'" class="w-28">
            <span class="row-sub mb-1 block">Uhrzeit</span>
            <input v-model="planTime" type="time" class="field" />
          </label>
        </div>
        <button v-if="selected.kind === 'idea'" type="submit" class="btn btn-primary btn-block" :disabled="act.pending.value">Einplanen</button>
        <button v-else type="submit" class="btn btn-tinted btn-block" :disabled="act.pending.value || planDay === selected.activity?.date">Auf diesen Tag verschieben</button>
      </form>
      <p v-if="act.error.value" class="error-text mt-2">{{ act.error.value }}</p>
    </section>

    <!-- Route des Tages -->
    <section v-if="day && dayStops.length" class="mt-5" aria-label="Route des Tages">
      <p class="section-label">Route am {{ dayLabel(day) }}</p>
      <p class="row-sub mb-2 px-1">{{ dayStops.length }} Stopps · {{ legLabel(dayTotal).replace(' · ', ' gesamt · ') }}</p>
      <ol class="group">
        <template v-for="(p, i) in dayStops" :key="p.key">
          <li v-if="i > 0" class="px-4 py-1 text-[0.8125rem]" :class="!legs[i - 1].arrival && legs[i - 1].m > LONG_LEG_M ? 'text-[#c05600] dark:text-[#ffb340]' : 'row-sub'">
            ↓ {{ legs[i - 1].arrival ? arrivalLabel(legs[i - 1].m) : legLabel(legs[i - 1].m) }}{{ !legs[i - 1].arrival && legs[i - 1].m > LONG_LEG_M ? ' – langer Weg' : '' }}
          </li>
          <li>
            <button type="button" class="row w-full text-left active:bg-fill" @click="select(p)">
              <span class="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-[0.8125rem] font-bold text-black" :style="{ background: dayColor(days, day) }">{{ i + 1 }}</span>
              <span class="min-w-0 flex-1">
                <span class="block font-medium">{{ p.title }}</span>
                <span v-if="p.subtitle" class="row-sub block">{{ p.subtitle }}</span>
              </span>
            </button>
          </li>
        </template>
      </ol>
      <div class="mt-3 grid gap-2 sm:grid-cols-2 lg:grid-cols-1">
        <button v-if="detail.canEdit && reorder" type="button" class="btn btn-tinted" :disabled="act.pending.value" @click="applyOrder">
          Kürzer sortieren (spart {{ legLabel(reorder.saved).split(' · ')[0] }})
        </button>
        <a v-if="mapsUrl" :href="mapsUrl" target="_blank" rel="noopener noreferrer" class="btn btn-primary text-center">In Google Maps öffnen</a>
      </div>
      <p class="row-sub mt-2 px-1">Wege als Luftlinie, Gehzeit grob geschätzt. Kürzer sortieren ändert nur Einträge ohne Uhrzeit.</p>
      <p v-if="dayWalk" class="row-sub mt-1 px-1">Zu Fuß geplant: ca. {{ kmText(dayWalk.m) }} · ca. {{ dayWalk.steps.toLocaleString('de-DE') }} Schritte</p>
    </section>
    <p v-else-if="day" class="row-sub mt-4 px-1">An diesem Tag ist noch nichts mit Ort eingeplant. Tippe eine Idee auf der Karte an, um sie einzuplanen.</p>
        </div>
      </div>
    </div>
  </div>
</template>
