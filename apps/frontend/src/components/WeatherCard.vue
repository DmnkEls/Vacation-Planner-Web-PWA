<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { config } from '../config';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { defaultFetchJson, describeCode, formatTemp, loadWeather, type Weather } from '../lib/weather';
import { mockFetchJson } from '../mock/mockWeather';
import { formatDate } from '../lib/format';

const props = defineProps<{ tripId: string; lat: number; lon: number; start?: string; end?: string }>();

const weather = ref<Weather | null>(null);
const stale = ref(false); // Anzeige stammt aus dem Zwischenspeicher
const loading = ref(true);

// Zwischenspeicher, damit das Wetter auch offline sichtbar bleibt (wird mit allen „vp:"-Daten beim Abmelden gelöscht).
const cacheKey = () => `vp:w:${props.tripId}:${props.lat},${props.lon},${props.start ?? ''},${props.end ?? ''}`;
function readCache(): Weather | null {
  try { return JSON.parse(localStorage.getItem(cacheKey()) ?? 'null'); } catch { return null; }
}

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

async function load() {
  const cached = readCache();
  if (cached && !weather.value) weather.value = cached;
  try {
    const fresh = await loadWeather(props.lat, props.lon, props.start, props.end, todayIso(), config.mock ? mockFetchJson : defaultFetchJson);
    weather.value = fresh;
    stale.value = false;
    try { localStorage.setItem(cacheKey(), JSON.stringify(fresh)); } catch { /* Speicher voll – egal */ }
  } catch {
    stale.value = weather.value !== null;
  } finally {
    loading.value = false;
  }
}

onMounted(load);
watch(() => [props.lat, props.lon, props.start, props.end], () => { weather.value = null; load(); });
useReloadOnSync(load);

const dayLabel = (d: string) => formatDate(d);
</script>

<template>
  <div v-if="weather || loading">
    <p class="section-label">{{ weather?.kind === 'climate' ? 'Typisches Wetter' : 'Wetter' }}</p>

    <p v-if="!weather" class="row-sub px-4">Lade Wetter …</p>

    <div v-else-if="weather.kind === 'forecast'" class="card p-2">
      <ul class="flex gap-1 overflow-x-auto" aria-label="Wettervorhersage">
        <li v-for="d in weather.days" :key="d.date" class="flex min-w-[68px] flex-1 flex-col items-center gap-1 rounded-xl px-2 py-3 text-center">
          <span class="row-sub">{{ dayLabel(d.date) }}</span>
          <span class="text-[1.75rem] leading-none" role="img" :aria-label="describeCode(d.code).label">{{ describeCode(d.code).icon }}</span>
          <span class="num text-[1.0625rem] font-semibold">{{ formatTemp(d.max) }}</span>
          <span class="num row-sub">{{ formatTemp(d.min) }}</span>
          <span v-if="d.rainChance !== null && d.rainChance >= 30" class="num text-[0.75rem] text-accent">{{ d.rainChance }} %</span>
        </li>
      </ul>
    </div>

    <div v-else class="card p-5">
      <div class="grid grid-cols-3 gap-4 text-center">
        <div><p class="num text-[1.75rem] font-semibold">{{ formatTemp(weather.avgMax) }}</p><p class="row-sub">tagsüber</p></div>
        <div><p class="num text-[1.75rem] font-semibold">{{ formatTemp(weather.avgMin) }}</p><p class="row-sub">nachts</p></div>
        <div><p class="num text-[1.75rem] font-semibold">{{ Math.round(weather.rainyDays) }}</p><p class="row-sub">Regentage</p></div>
      </div>
      <p class="row-sub mt-4">Mittel aus den letzten {{ weather.years }} Jahren für denselben Zeitraum – die Vorhersage folgt rund zwei Wochen vor Reisebeginn.</p>
    </div>

    <p v-if="stale" class="row-sub mt-2 px-4">Offline – zuletzt geladener Stand.</p>
    <p class="row-sub mt-2 px-4">Wetterdaten: <a href="https://open-meteo.com/" class="text-accent underline" target="_blank" rel="noopener">Open-Meteo</a></p>
  </div>
</template>
