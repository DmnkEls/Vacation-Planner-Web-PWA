<script setup lang="ts">
// Vorschau der Reisekarte auf der Übersicht am Computer: dieselben Orte und Farben wie auf der Karte, aber ohne Bedienung.
// Die ganze Fläche führt zur Karte. TripOverview lädt sie nur dort, damit das Handy MapLibre nicht mitlädt.
import 'maplibre-gl/dist/maplibre-gl.css';
import '../map.css';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { Map as MapLibreMap, Marker } from 'maplibre-gl';
import type { AccommodationOptionDto, ActivityDto, RouteDto, TripDto } from '../api/client';
import { tripDays } from '../lib/activities';
import { bounds, dayColor, tripPoints, type MapPoint } from '../lib/tripMap';

const props = defineProps<{ trip: TripDto; activities: ActivityDto[]; stays: AccommodationOptionDto[]; routes: RouteDto[] }>();

const days = computed(() => tripDays(props.trip.startDate, props.trip.endDate));
/** Ohne Flughäfen, sonst zeigt der Ausschnitt halb Europa. */
const points = computed(() => tripPoints(props.activities, props.stays, props.routes).filter((p) => p.kind !== 'route' && p.kind !== 'stop'));

const container = ref<HTMLElement | null>(null);
const failed = ref(false);
let map: MapLibreMap | null = null;
let maplibre: typeof import('maplibre-gl') | null = null;
let markers: Marker[] = [];

function pin(p: MapPoint): HTMLElement {
  const el = document.createElement('div');
  el.className = `map-pin map-pin-${p.kind}`;
  el.setAttribute('aria-hidden', 'true');
  if (p.kind === 'activity') el.style.background = dayColor(days.value, p.day);
  el.textContent = p.kind === 'activity' ? String(p.order ?? '') : p.kind === 'port' ? '⚓' : '⌂';
  return el;
}
function draw() {
  if (!map || !maplibre) return;
  markers.forEach((m) => m.remove());
  markers = points.value.map((p) => new maplibre!.Marker({ element: pin(p) }).setLngLat([p.lon, p.lat]).addTo(map!));
  const b = bounds(points.value);
  if (b) map.fitBounds(b, { padding: 40, maxZoom: 12, duration: 0 });
}
watch(points, draw);

onMounted(async () => {
  try {
    maplibre = await import('maplibre-gl');
    if (!container.value) return; // inzwischen weitergeklickt
    const dark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    map = new maplibre.Map({
      container: container.value,
      style: `https://tiles.openfreemap.org/styles/${dark ? 'dark' : 'liberty'}`,
      center: [props.trip.longitude ?? 10, props.trip.latitude ?? 50],
      zoom: props.trip.latitude != null ? 9 : 3,
      interactive: false,
      attributionControl: { compact: true },
    });
    draw();
  } catch (e) {
    failed.value = true;
    console.warn('Karte', e);
  }
});
onUnmounted(() => {
  markers.forEach((m) => m.remove());
  map?.remove();
});
</script>

<template>
  <section aria-label="Karte">
    <h2 class="section-label">Karte</h2>
    <div class="card relative">
      <div ref="container" class="h-64 w-full bg-fill"></div>
      <p v-if="failed" class="row-sub absolute inset-x-0 top-1/2 text-center">Die Karte ließ sich nicht laden.</p>
      <!-- Liegt über der Karte, aber unter dem Quellenhinweis von MapLibre (z-index 2) -->
      <RouterLink :to="{ name: 'trip-map', params: { id: trip.id } }" class="absolute inset-0 z-[1] rounded-[var(--radius-card)] focus-visible:-outline-offset-2" aria-label="Karte öffnen" />
    </div>
  </section>
</template>
