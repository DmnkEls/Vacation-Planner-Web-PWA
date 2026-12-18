<script setup lang="ts">
// Tab „Welt“: Weltkarte mit besuchten Ländern (grau, besuchte leuchten) und eine Bucketlist daraus.
import { computed, onMounted, ref } from 'vue';
import { useTripsStore } from '../stores/trips';
import { todayIso } from '../lib/format';
import { suggest, visitedCountries, type Country } from '../lib/world';

const trips = useTripsStore();
const mode = ref<'visited' | 'bucket'>('visited');
const countries = ref<Country[]>([]);
const ready = ref(false);

onMounted(async () => {
  const [{ feature }, topo] = await Promise.all([
    import('topojson-client'),
    import('world-atlas/countries-110m.json'),
  ]);
  // topojson-client liefert GeoJSON-Features; wir behalten nur Name und Polygone (Antarktis ausgelassen)
  const fc = feature(topo.default as never, (topo.default as never as { objects: { countries: never } }).objects.countries) as unknown as {
    features: { properties: { name: string }; geometry: { type: string; coordinates: number[][][] | number[][][][] } }[];
  };
  countries.value = fc.features
    .filter((f) => f.properties.name !== 'Antarctica')
    .map((f) => ({
      name: f.properties.name,
      polygons: f.geometry.type === 'Polygon' ? [f.geometry.coordinates as number[][][]] : (f.geometry.coordinates as number[][][][]),
    }));
  if (!trips.trips.length) await trips.load();
  ready.value = true;
});

const visited = computed(() => visitedCountries(trips.trips, todayIso(), countries.value));
const suggestions = computed(() => suggest(visited.value));
const visitedList = computed(() => [...visited.value].sort((a, b) => a.localeCompare(b, 'de')));

/** Equirektanische Projektion: 360 × 180 Einheiten. */
function pathOf(c: Country): string {
  return c.polygons
    .map((poly) => poly[0]?.map(([lon, lat], i) => `${i ? 'L' : 'M'}${(lon + 180).toFixed(1)} ${(90 - lat).toFixed(1)}`).join('') + 'Z')
    .join('');
}
</script>

<template>
  <div class="mx-auto max-w-[640px] pb-8">
    <h1 class="large-title mt-1 px-1">Welt</h1>
    <p class="row-sub px-1">{{ visitedList.length }} {{ visitedList.length === 1 ? 'Land' : 'Länder' }} besucht</p>

    <div class="mt-4 flex gap-2" role="group" aria-label="Ansicht wählen">
      <button type="button" class="chip-btn" :class="{ active: mode === 'visited' }" :aria-pressed="mode === 'visited'" @click="mode = 'visited'">Besucht</button>
      <button type="button" class="chip-btn" :class="{ active: mode === 'bucket' }" :aria-pressed="mode === 'bucket'" @click="mode = 'bucket'">Bucketlist</button>
    </div>

    <section v-if="mode === 'visited'" class="mt-4">
      <div class="card overflow-hidden p-2" role="img" aria-label="Weltkarte: besuchte Länder sind hervorgehoben">
        <svg v-if="ready" viewBox="0 0 360 180" class="block w-full">
          <path
            v-for="c in countries" :key="c.name" :d="pathOf(c)"
            :fill="visited.has(c.name) ? '#4fc3ff' : '#2a2a30'" stroke="#0b0b0d" stroke-width="0.3"
          />
        </svg>
        <p v-else class="row-sub p-4 text-center">Karte wird geladen …</p>
      </div>
      <p v-if="visitedList.length === 0" class="row-sub mt-3 px-1">
        Noch keine besuchten Länder. Sobald eine begonnene Reise Koordinaten hat, leuchtet das Land hier auf.
      </p>
      <ul v-else class="group mt-3">
        <li v-for="name in visitedList" :key="name" class="px-4 py-3 font-medium">{{ name }}</li>
      </ul>
    </section>

    <section v-else class="mt-4">
      <p class="row-sub px-1">Vorschläge aus deinen besuchten Ländern. Stand der Reisen dieser App; Länder ohne Bezug kommen nach hinten.</p>
      <ul class="group mt-3">
        <li v-for="s in suggestions" :key="s.name" class="px-4 py-3">
          <p class="font-semibold">{{ s.name }}</p>
          <p class="row-sub">{{ s.blurb }}</p>
          <p v-if="s.because.length" class="mt-1 text-[0.8125rem] text-accent">Weil du {{ s.because.join(' und ') }} besucht hast</p>
        </li>
      </ul>
    </section>
  </div>
</template>
