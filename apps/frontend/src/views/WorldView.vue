<script setup lang="ts">
// Tab „Welt“: ein Globus mit allen Ländern – nicht bereist grau, bereist blau, geplant orange.
// Ein Land antippen öffnet unten ein Blatt mit den Reisen dorthin. Alles lokal und offline:
// Ländergrenzen aus world-atlas (Natural Earth 50 m, gemeinfrei), keine Kacheln von außen.
// 50 m statt 110 m, damit Inseln wie Madeira, Teneriffa oder Mallorca den richtigen Ländern gehören.
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue';
import { RouterLink } from 'vue-router';
import type { GeoJSONSource, Map as MapLibreMap } from 'maplibre-gl';
import PageHead from '../components/PageHead.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import { useFillHeight } from '../lib/useFillHeight';
import { useTripsStore } from '../stores/trips';
import { countdownLabel, formatRange, todayIso } from '../lib/format';
import { api } from '../api/client';
import { countryTrips, portStops, regionTrips, routeStops, splitRegions, suggest, unwrapRing, visitedCountries, type Country, type Region, type Stop } from '../lib/world';

type Filter = 'all' | 'been' | 'planned' | 'bucket';
interface Feature { type: 'Feature'; id?: string; properties: { name: string; region?: string }; geometry: { type: string; coordinates: unknown } }

const BEEN = '#4fc3ff';
const PLANNED = '#ffb340';
const LAND = '#3a4256';
const OCEAN = '#070b14';

const trips = useTripsStore();
const filter = ref<Filter>('all');
const tab = ref<'globe' | 'list'>('globe');
const countries = shallowRef<Country[]>([]);
const features = shallowRef<Feature[]>([]);
const regions = shallowRef<Region[]>([]);
/** Halte je Reise: Strecken-Zwischenstopps und Häfen aus dem Hafenplan zählen als besuchte Orte (z. B. Funchal auf der Kreuzfahrt). */
const routes = shallowRef<Map<string, readonly Stop[]>>(new Map());
const germanNames = shallowRef<Map<string, string>>(new Map());
const selected = ref<string | null>(null);
/** true: `selected` ist ein Regionsschlüssel (Klick auf die Karte), sonst ein Ländername (Liste). */
const selectedRegion = ref(false);
const ready = ref(false);
const container = ref<HTMLDivElement | null>(null);
const map = shallowRef<MapLibreMap | null>(null);
const mapError = ref(false);
let spinning = true;

const today = todayIso();
const byCountry = computed(() => countryTrips(trips.trips, today, countries.value, routes.value));
const byRegion = computed(() => regionTrips(trips.trips, today, regions.value, routes.value));
const beenCount = computed(() => [...byCountry.value.values()].filter((c) => c.state === 'been').length);
const plannedCount = computed(() => [...byCountry.value.values()].filter((c) => c.state === 'planned').length);
const FILTERS = computed((): [Filter, string][] => [
  ['all', 'Alle'], ['been', `${beenCount.value} bereist`], ['planned', `${plannedCount.value} geplant`], ['bucket', 'Bucketlist'],
]);
const TABS = computed(() => [{ id: 'globe' as const, label: 'Globus' }, { id: 'list' as const, label: `Länder (${byCountry.value.size})` }]);
const suggestions = computed(() => suggest(visitedCountries(trips.trips, today, countries.value, routes.value)));

const germanName = (name: string) => germanNames.value.get(name) ?? name;
const sheet = computed(() => {
  if (!selected.value) return null;
  // Auf der Karte gewählt: Region (Insel oder Festland); aus der Liste: das ganze Land
  const region = selectedRegion.value ? regions.value.find((r) => r.key === selected.value) : undefined;
  const country = region?.country ?? selected.value;
  const entry = region ? byRegion.value.get(region.key) : byCountry.value.get(country);
  const tips = region?.label ? [] : suggestions.value.filter((s) => s.country === country).slice(0, 2);
  const name = region?.label ? `${region.label} · ${germanName(country)}` : germanName(country);
  return { name, entry, tips };
});
const listed = computed(() =>
  [...byCountry.value.entries()]
    .map(([name, entry]) => ({ name, label: germanName(name), entry }))
    .filter((c) => filter.value === 'all' || c.entry.state === filter.value)
    .sort((a, b) => a.label.localeCompare(b.label, 'de')),
);

/** Kartendaten: jedes Land bekommt seinen Zustand, gefiltert nach dem gewählten Chip. */
function data() {
  return {
    type: 'FeatureCollection' as const,
    features: features.value.map((f) => {
      const state = byRegion.value.get(f.properties.region ?? f.properties.name)?.state ?? 'none';
      const shown = filter.value === 'all' || filter.value === 'bucket' || filter.value === state ? state : 'none';
      return { ...f, properties: { ...f.properties, state: shown } };
    }),
  };
}

async function loadCountries() {
  const [{ feature }, topo, iso, de] = await Promise.all([
    import('topojson-client'),
    import('world-atlas/countries-50m.json'),
    import('i18n-iso-countries'),
    import('i18n-iso-countries/langs/de.json'),
  ]);
  const t = topo.default as never as { objects: { countries: never } };
  const fc = feature(t as never, t.objects.countries) as unknown as { features: Feature[] };
  const list = fc.features.filter((f) => f.properties.name !== 'Antarctica');
  const lib = ((iso as { default?: unknown }).default ?? iso) as typeof import('i18n-iso-countries');
  lib.registerLocale(((de as { default?: unknown }).default ?? de) as never);
  const extra: Record<string, string> = { 'N. Cyprus': 'Nordzypern', Somaliland: 'Somaliland', Kosovo: 'Kosovo' };
  const names = new Map<string, string>();
  for (const f of list) {
    const alpha2 = f.id ? lib.numericToAlpha2(f.id) : undefined;
    names.set(f.properties.name, (alpha2 && lib.getName(alpha2, 'de')) || extra[f.properties.name] || f.properties.name);
  }
  germanNames.value = names;
  countries.value = list.map((f) => ({
    name: f.properties.name,
    polygons: f.geometry.type === 'Polygon' ? [f.geometry.coordinates as number[][][]] : (f.geometry.coordinates as number[][][][]),
  }));
  // Eine Fläche je Region, damit Inseln eigen gefärbt und angetippt werden; für die Karte ohne Sprung
  // an der Datumsgrenze, die Punktsuche nutzt weiter die Originalringe
  regions.value = splitRegions(countries.value);
  features.value = regions.value.map((r) => ({
    type: 'Feature' as const,
    properties: { name: r.country, region: r.key },
    geometry: { type: 'MultiPolygon', coordinates: r.polygons.map((p) => p.map(unwrapRing)) },
  }));
}

/** Strecken und Hafenpläne aller Reisen nachladen; fehlt eines, zählt nur das Reiseziel. */
async function loadRoutes() {
  const relevant = trips.trips.filter((t) => t.status !== 'IDEA');
  const results = await Promise.all(relevant.map(async (t) => {
    const [rs, ss] = await Promise.all([api.listRoutes(t.id).catch(() => []), api.listAccommodation(t.id).catch(() => [])]);
    return [t.id, [...routeStops(rs), ...portStops(ss)]] as const;
  }));
  routes.value = new Map(results);
}

/** Mittelpunkt der Reiseziele (grob), damit der Globus dort startet. */
function startCenter(): [number, number] {
  const pts: [number, number][] = [];
  for (const e of byCountry.value.values()) {
    for (const t of [...e.been, ...e.planned]) if (t.longitude != null && t.latitude != null) pts.push([t.longitude, t.latitude]);
  }
  if (!pts.length) return [10, 35];
  const lon = pts.reduce((s, p) => s + p[0], 0) / pts.length;
  const lat = pts.reduce((s, p) => s + p[1], 0) / pts.length;
  return [lon, Math.max(-40, Math.min(55, lat))];
}

async function initMap() {
  if (!container.value) return;
  try {
    const maplibre = await import('maplibre-gl');
    spinning = !window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    const m = new maplibre.Map({
      container: container.value,
      center: startCenter(),
      zoom: 0.9,
      minZoom: 0.6,
      maxZoom: 6,
      attributionControl: false,
      dragRotate: false,
      style: {
        version: 8,
        projection: { type: 'globe' },
        sky: {
          'sky-color': '#05070c',
          'horizon-color': '#1d3a66',
          'fog-color': '#05070c',
          'sky-horizon-blend': 0.6,
          'horizon-fog-blend': 0.8,
          'fog-ground-blend': 0.9,
          'atmosphere-blend': ['interpolate', ['linear'], ['zoom'], 0, 1, 4, 0.6, 6, 0],
        },
        sources: { countries: { type: 'geojson', data: data() as never } },
        layers: [
          { id: 'ocean', type: 'background', paint: { 'background-color': OCEAN } },
          {
            id: 'land', type: 'fill', source: 'countries',
            paint: { 'fill-color': ['match', ['get', 'state'], 'been', BEEN, 'planned', PLANNED, LAND] },
          },
          {
            id: 'glow', type: 'line', source: 'countries', filter: ['!=', ['get', 'state'], 'none'],
            paint: {
              'line-color': ['match', ['get', 'state'], 'been', BEEN, PLANNED],
              'line-width': 4, 'line-blur': 5, 'line-opacity': 0.35,
            },
          },
          {
            // Kräftige Grenzen, damit bereiste Nachbarländer nicht zu einer Fläche verschmelzen
            id: 'borders', type: 'line', source: 'countries',
            layout: { 'line-join': 'round' },
            paint: {
              'line-color': ['match', ['get', 'state'], 'none', OCEAN, '#0b1a2e'],
              'line-width': ['interpolate', ['linear'], ['zoom'], 0.6, 0.9, 3, 1.6, 6, 2.4],
            },
          },
          {
            id: 'selected', type: 'line', source: 'countries', filter: ['==', ['get', 'name'], ''],
            paint: { 'line-color': '#ffffff', 'line-width': 2 },
          },
        ],
      },
    });
    map.value = m;
    const stop = () => { spinning = false; };
    m.on('mousedown', stop);
    m.on('touchstart', stop);
    m.on('wheel', stop);
    // Langsames Drehen, bis jemand die Karte anfasst
    const spin = () => {
      if (!spinning || selected.value) return;
      const c = m.getCenter();
      m.easeTo({ center: [c.lng - 6, c.lat], duration: 1600, easing: (x: number) => x });
    };
    m.on('moveend', spin);
    m.on('load', spin);
    m.on('click', (e) => {
      const hit = m.queryRenderedFeatures(e.point, { layers: ['land'] })[0];
      const key = hit?.properties?.region as string | undefined;
      selectedRegion.value = true;
      selected.value = key ?? null;
      spinning = false;
      if (key) m.easeTo({ center: e.lngLat, duration: 600 });
    });
  } catch {
    mapError.value = true;
  }
}

// Der Globus füllt den Platz bis zur Tab-Leiste
const globe = ref<HTMLElement | null>(null);
const fitGlobe = useFillHeight(globe, { min: 300, onChange: () => map.value?.resize() });
watch([tab, filter], () => void nextTick(fitGlobe));

/** Land aus der Liste wählen: zum Globus wechseln, das Blatt öffnen und dorthin drehen. */
function select(name: string) {
  tab.value = 'globe';
  selectedRegion.value = false;
  selected.value = name;
  spinning = false;
  const t = [...(byCountry.value.get(name)?.planned ?? []), ...(byCountry.value.get(name)?.been ?? [])][0];
  if (t?.longitude != null && t.latitude != null) map.value?.easeTo({ center: [t.longitude, t.latitude], zoom: 2.2, duration: 900 });
}

watch([filter, byRegion, features], () => {
  (map.value?.getSource('countries') as GeoJSONSource | undefined)?.setData(data() as never);
});
watch(selected, (key) => map.value?.setFilter('selected', ['==', ['get', selectedRegion.value ? 'region' : 'name'], key ?? '']));
watch(filter, () => { selected.value = null; });

onMounted(async () => {
  await Promise.all([loadCountries(), trips.trips.length ? Promise.resolve() : trips.load()]);
  ready.value = true;
  await initMap();
  await loadRoutes();
});
onBeforeUnmount(() => map.value?.remove());
</script>

<template>
  <div>
    <PageHead title="Welt" />
    <SegmentedTabs v-model="tab" class="mt-2" :tabs="TABS" label="Ansicht" prefix="world" />
    <!-- py-1: Platz für die Trefferflächen der Knöpfe (.chip-btn), sonst lässt sich die Zeile senkrecht schieben -->
    <div class="-mx-4 my-2 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none]" role="group" aria-label="Länder filtern">
      <button
        v-for="f in FILTERS" :key="f[0]" type="button" class="chip-btn !px-3"
        :class="{ active: filter === f[0] }" :aria-pressed="filter === f[0]" @click="filter = f[0]"
      >{{ f[1] }}</button>
    </div>

    <div id="world-panel" role="tabpanel" :aria-labelledby="`world-tab-${tab}`">
    <section v-show="tab === 'globe' && filter !== 'bucket'" ref="globe" class="globe-wrap" aria-label="Globus: bereiste und geplante Länder">
      <div ref="container" class="globe" />
      <p v-if="!ready" class="globe-msg">Globus wird geladen …</p>
      <p v-else-if="mapError" class="globe-msg">Der Globus braucht WebGL. „Länder“ zeigt dieselben als Liste.</p>

      <div class="legend" aria-hidden="true">
        <span><i :style="{ background: LAND }" />Nicht bereist</span>
        <span><i :style="{ background: BEEN }" />Bereist</span>
        <span><i :style="{ background: PLANNED }" />Geplant</span>
      </div>

      <Transition name="sheet">
        <div v-if="sheet" class="sheet" role="dialog" :aria-label="sheet.name">
          <div class="flex items-start justify-between gap-3">
            <div>
              <p class="text-[1.1875rem] font-bold">{{ sheet.name }}</p>
              <p class="sub">
                <template v-if="sheet.entry">
                  <span v-if="sheet.entry.been.length">{{ sheet.entry.been.length }} {{ sheet.entry.been.length === 1 ? 'Reise' : 'Reisen' }} bereist</span>
                  <span v-if="sheet.entry.been.length && sheet.entry.planned.length"> · </span>
                  <span v-if="sheet.entry.planned.length">{{ sheet.entry.planned.length }} geplant</span>
                </template>
                <template v-else>Noch nicht bereist</template>
              </p>
            </div>
            <button type="button" class="close" aria-label="Schließen" @click="selected = null">✕</button>
          </div>
          <ul v-if="sheet.entry" class="mt-2">
            <li v-for="t in sheet.entry.planned" :key="t.id">
              <RouterLink :to="{ name: 'trip', params: { id: t.id } }" class="trip">
                <span class="min-w-0"><span class="block truncate font-medium">{{ t.title }}</span><span class="sub block">{{ formatRange(t.startDate, t.endDate) }}</span></span>
                <span class="tag tag-plan">{{ countdownLabel(t.startDate, t.endDate) ?? 'geplant' }}</span>
              </RouterLink>
            </li>
            <li v-for="t in sheet.entry.been" :key="t.id">
              <RouterLink :to="{ name: 'trip', params: { id: t.id } }" class="trip">
                <span class="min-w-0"><span class="block truncate font-medium">{{ t.title }}</span><span class="sub block">{{ formatRange(t.startDate, t.endDate) }}</span></span>
                <span class="tag tag-been">bereist</span>
              </RouterLink>
            </li>
          </ul>
          <ul v-else-if="sheet.tips.length" class="mt-2">
            <li v-for="s in sheet.tips" :key="s.name" class="trip"><span><span class="block font-medium">{{ s.name }}</span><span class="sub block">{{ s.blurb }}</span></span></li>
          </ul>
        </div>
      </Transition>
    </section>

    <section v-if="tab === 'list' && filter !== 'bucket'" aria-label="Länder">
      <p v-if="listed.length === 0" class="row-sub px-1">
        Noch keine Länder. Sobald eine Reise ein Ziel mit Koordinaten hat, leuchtet das Land auf.
      </p>
      <ul v-else class="group">
        <li v-for="c in listed" :key="c.name">
          <button type="button" class="row w-full justify-between text-left active:bg-fill" @click="select(c.name)">
            <span class="font-medium">{{ c.label }}</span>
            <span class="chip" :class="c.entry.state === 'been' ? 'chip-accent' : 'chip-reserved'">{{ c.entry.state === 'been' ? 'bereist' : 'geplant' }}</span>
          </button>
        </li>
      </ul>
    </section>

    <section v-if="filter === 'bucket'">
      <p class="row-sub px-1">Vorschläge aus deinen bereisten Ländern. Länder ohne Bezug kommen nach hinten.</p>
      <ul class="group mt-3">
        <li v-for="s in suggestions" :key="s.name" class="px-4 py-3">
          <p class="font-semibold">{{ s.name }}</p>
          <p class="row-sub">{{ s.blurb }}</p>
          <p v-if="s.because.length" class="mt-1 text-[0.8125rem] text-accent">Weil du {{ s.because.map(germanName).join(' und ') }} bereist hast</p>
        </li>
      </ul>
    </section>
    </div>
  </div>
</template>

<style scoped>
.globe-wrap {
  position: relative;
  min-height: 300px; /* die Höhe setzt useFillHeight */
  border-radius: 22px;
  overflow: hidden;
  background: radial-gradient(120% 90% at 50% 45%, #0f1a2e 0%, #05070c 70%);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.06);
}
.globe { position: absolute; inset: 0; }
.globe-msg { position: absolute; left: 0; right: 0; top: 45%; text-align: center; color: #a1a1a8; font-size: 0.875rem; padding: 0 24px; }
.legend {
  position: absolute; left: 10px; top: 10px;
  display: flex; gap: 12px; padding: 7px 10px; border-radius: 12px;
  font-size: 0.75rem; color: #d1d1d6;
  background: rgba(14, 16, 22, 0.72); backdrop-filter: blur(10px); -webkit-backdrop-filter: blur(10px);
}
.legend i { display: inline-block; width: 10px; height: 10px; border-radius: 3px; margin-right: 6px; vertical-align: -1px; }
.sheet {
  position: absolute; left: 8px; right: 8px; bottom: 8px; max-height: 55%; overflow: auto;
  padding: 14px 16px; border-radius: 18px; color: #f2f2f7;
  background: rgba(28, 28, 32, 0.86); backdrop-filter: blur(18px); -webkit-backdrop-filter: blur(18px);
  box-shadow: 0 10px 30px rgba(0, 0, 0, 0.45), inset 0 0 0 1px rgba(255, 255, 255, 0.06);
}
.sub { color: #a1a1a8; font-size: 0.8125rem; }
.close { width: 30px; height: 30px; flex: none; border-radius: 15px; background: rgba(255, 255, 255, 0.1); color: #d1d1d6; font-size: 0.8rem; }
.trip { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 10px 0; border-top: 1px solid rgba(255, 255, 255, 0.08); }
.tag { flex: none; font-size: 0.6875rem; font-weight: 600; padding: 2px 8px; border-radius: 7px; }
.tag-been { background: rgba(79, 195, 255, 0.16); color: #4fc3ff; }
.tag-plan { background: rgba(255, 179, 64, 0.16); color: #ffb340; }
.sheet-enter-active, .sheet-leave-active { transition: transform 0.22s ease, opacity 0.22s ease; }
.sheet-enter-from, .sheet-leave-to { transform: translateY(16px); opacity: 0; }
</style>
