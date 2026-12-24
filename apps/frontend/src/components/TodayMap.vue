<script setup lang="ts">
// Karte der Heute-Ansicht (#222): Stopps des Tages, nächster Stopp hervorgehoben, optional die Linie vom eigenen
// Standort. Der Standort wird nur nach Klick auf „Standort zeigen“ abgefragt und nicht gespeichert.
import { onMounted, onUnmounted, ref, shallowRef, watch } from 'vue';
import 'maplibre-gl/dist/maplibre-gl.css';
import '../map.css';
import type { Map as MapLibreMap, Marker } from 'maplibre-gl';
import { mapPins, routeToNext, type MapPin, type TodayStop, nextStop } from '../lib/todayMode';

const props = defineProps<{ stops: TodayStop[] }>();

const container = ref<HTMLDivElement | null>(null);
const map = shallowRef<MapLibreMap | null>(null);
const mapError = ref<string | null>(null);
const me = ref<{ lat: number; lon: number } | null>(null);
const locating = ref(false);
const locateError = ref<string | null>(null);
let markers: Marker[] = [];
let maplibre: typeof import('maplibre-gl') | null = null;
let watchId: number | null = null;
const dark = typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches;

const pinColor: Record<MapPin['state'], string> = { next: '#ff9f0a', open: '#0a84ff', done: '#8e8e93' };

function markerElement(p: MapPin): HTMLElement {
  const el = document.createElement('div');
  const size = p.state === 'next' ? 22 : 14;
  el.setAttribute('role', 'img');
  el.setAttribute('aria-label', p.label);
  el.style.cssText = `width:${size}px;height:${size}px;border-radius:50%;border:2px solid #fff;background:${pinColor[p.state]};box-shadow:0 1px 3px rgba(0,0,0,.35)`;
  return el;
}

function draw() {
  const m = map.value;
  if (!m || !maplibre) return;
  markers.forEach((mk) => mk.remove());
  const pins = mapPins(props.stops, nextStop(props.stops));
  markers = pins.map((p) => new maplibre!.Marker({ element: markerElement(p) }).setLngLat([p.lon, p.lat]).addTo(m));

  const line = routeToNext(me.value, nextStop(props.stops));
  (m.getSource('today-route') as import('maplibre-gl').GeoJSONSource | undefined)?.setData({
    type: 'FeatureCollection',
    features: line ? [line] : [],
  });

  // Ausschnitt: alle Punkte und der eigene Standort, sonst der erste Stopp
  const pts = [...pins.map((p) => [p.lon, p.lat] as [number, number]), ...(me.value ? [[me.value.lon, me.value.lat] as [number, number]] : [])];
  if (pts.length === 1) m.jumpTo({ center: pts[0], zoom: 14 });
  else if (pts.length > 1) {
    const lons = pts.map((p) => p[0]);
    const lats = pts.map((p) => p[1]);
    m.fitBounds([[Math.min(...lons), Math.min(...lats)], [Math.max(...lons), Math.max(...lats)]], { padding: 40, maxZoom: 15, animate: false });
  }
}

async function initMap() {
  if (!container.value) return;
  try {
    maplibre = await import('maplibre-gl');
    const m = new maplibre.Map({
      container: container.value,
      style: `https://tiles.openfreemap.org/styles/${dark ? 'dark' : 'liberty'}`,
      center: [10, 50],
      zoom: 3,
      attributionControl: { compact: true },
    });
    m.addControl(new maplibre.NavigationControl({ showCompass: false }), 'bottom-right');
    m.on('load', () => {
      m.addSource('today-route', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
      m.addLayer({
        id: 'today-route', type: 'line', source: 'today-route',
        paint: { 'line-color': '#ff9f0a', 'line-width': 3, 'line-dasharray': [1, 1.5] },
        layout: { 'line-cap': 'round' },
      });
      draw();
    });
    map.value = m;
  } catch {
    mapError.value = 'Karte konnte nicht geladen werden. Die Liste unten bleibt verfügbar.';
  }
}

function locate() {
  if (!('geolocation' in navigator)) {
    locateError.value = 'Standort ist auf diesem Gerät nicht verfügbar.';
    return;
  }
  locating.value = true;
  locateError.value = null;
  watchId = navigator.geolocation.watchPosition(
    (pos) => {
      locating.value = false;
      me.value = { lat: pos.coords.latitude, lon: pos.coords.longitude };
      draw();
    },
    () => {
      locating.value = false;
      locateError.value = 'Standort wurde nicht freigegeben.';
      stopLocate();
    },
    { enableHighAccuracy: false, maximumAge: 30_000 },
  );
}

function stopLocate() {
  if (watchId != null) navigator.geolocation.clearWatch(watchId);
  watchId = null;
  me.value = null;
  draw();
}

watch(() => props.stops, draw, { deep: true });

onMounted(() => { void initMap(); });
onUnmounted(() => {
  stopLocate();
  markers.forEach((mk) => mk.remove());
  map.value?.remove();
});
</script>

<template>
  <section class="card mt-4 overflow-hidden" aria-label="Karte">
    <div class="flex items-center justify-between gap-2 px-3 pt-3">
      <p class="row-sub">Karte: Stopps des Tages</p>
      <button v-if="!me" type="button" class="chip-btn" :disabled="locating" @click="locate">
        {{ locating ? 'Standort wird gesucht…' : 'Standort zeigen' }}
      </button>
      <button v-else type="button" class="chip-btn" @click="stopLocate">Standort ausblenden</button>
    </div>
    <p v-if="locateError" class="error-text px-3 pt-1">{{ locateError }}</p>
    <p v-if="mapError" class="error-text px-3 pt-1">{{ mapError }}</p>
    <div ref="container" class="mt-2 h-[240px] w-full" />
  </section>
</template>
