<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { api, type AccommodationOptionDto, type ClimateDto, type DailyForecastDto } from '../api/client';
import InfoTip from './InfoTip.vue';
import WeatherIcon from './WeatherIcon.vue';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { todayIso } from '../lib/format';
import {
  ageLabel, assembleDays, dayTitle, describeCode, formatTemp, oldestFetchedAt, standLabel,
  tripDayRange, weatherErrorMessage, weatherSegments, type DayWeather,
} from '../lib/weather';

const props = defineProps<{ tripId: string; lat: number; lon: number; start?: string; end?: string }>();

/** Was die Karte zeigt; wird offline im localStorage gehalten (mit allen „vp:“-Daten beim Abmelden gelöscht). */
interface Snapshot {
  rows: DayWeather[];
  fetchedAt: string | null;
  climate: ClimateDto | null;
  climatePlace?: string | null;
  savedAt: string;
}

const rows = ref<DayWeather[]>([]);
const fetchedAt = ref<string | null>(null);
const climate = ref<ClimateDto | null>(null);
const climatePlace = ref<string | null>(null); // Ort (Unterkunft), für den das typische Wetter gezeigt wird
const stale = ref(false); // Anzeige stammt aus dem Zwischenspeicher, der Wetterdienst antwortet nicht
const hint = ref<string | null>(null);
const loading = ref(true);
const refreshing = ref(false);
const error = ref<string | null>(null);
const now = ref(new Date()); // für das Alter der Daten; jede Minute neu, damit die Angabe nicht einfriert

const cacheKey = () => `vp:w:${props.tripId}`;
/** Zahl der Tage eines Abschnitts (inklusive). */
const length = (s: { from: string; to: string }) => Math.round((Date.parse(s.to) - Date.parse(s.from)) / 86_400_000) + 1;
function readCache(): Snapshot | null {
  try { return JSON.parse(localStorage.getItem(cacheKey()) ?? 'null'); } catch { return null; }
}
function saveCache() {
  const snapshot: Snapshot = { rows: rows.value, fetchedAt: fetchedAt.value, climate: climate.value, climatePlace: climatePlace.value, savedAt: new Date().toISOString() };
  try { localStorage.setItem(cacheKey(), JSON.stringify(snapshot)); } catch { /* Speicher voll – egal */ }
}
function showSnapshot(snapshot: Snapshot, isStale: boolean) {
  rows.value = snapshot.rows ?? [];
  fetchedAt.value = snapshot.fetchedAt ?? null;
  climate.value = snapshot.climate ?? null;
  climatePlace.value = snapshot.climatePlace ?? null;
  stale.value = isStale;
}

async function load(refresh = false) {
  const range = tripDayRange({ startDate: props.start, endDate: props.end }, todayIso());
  if (!range) {
    rows.value = [];
    climate.value = null;
    loading.value = false;
    return;
  }
  if (refresh) refreshing.value = true; else loading.value = true;
  try {
    // Die Unterkünfte sagen, an welchen Tagen welches Wetter gefragt ist (#20); ohne sie gilt das Reiseziel.
    const options = await api.listAccommodation(props.tripId).catch(() => [] as AccommodationOptionDto[]);
    const segments = weatherSegments({ latitude: props.lat, longitude: props.lon }, options, range);
    const responses = await Promise.all(segments.map((s) => api.dailyForecast(s.lat, s.lon, range.from, range.to, refresh)));
    const byKey = new Map(segments.map((s, i) => [s.key, responses[i]] as [string, DailyForecastDto]));
    rows.value = assembleDays(segments, byKey, range);
    fetchedAt.value = oldestFetchedAt(responses);
    stale.value = responses.some((r) => r.stale);
    hint.value = responses.find((r) => r.stale)?.hint ?? null;
    error.value = null;
    // Liegt keiner der Tage im Vorhersagefenster, zeigen wir das typische Wetter derselben Tage – am Ort, an dem die meisten Tage liegen.
    const main = segments.length ? segments.reduce((best, s) => (length(s) > length(best) ? s : best), segments[0]) : null;
    climatePlace.value = main?.place ?? null;
    climate.value = rows.value.some((r) => r.kind === 'forecast') || !main
      ? null
      : await api.climate(main.lat, main.lon, range.from, range.to).catch(() => null);
    saveCache();
  } catch (e) {
    const cached = readCache();
    if (rows.value.length || (cached && cached.rows?.length)) {
      // letzte Werte bleiben stehen, mit Hinweis
      if (!rows.value.length && cached) showSnapshot(cached, true);
      stale.value = true;
      hint.value = 'Der Wetterdienst antwortet gerade nicht – das sind die zuletzt geladenen Werte.';
    } else {
      error.value = weatherErrorMessage(e);
    }
  } finally {
    loading.value = false;
    refreshing.value = false;
    now.value = new Date();
  }
}

onMounted(() => { void load(); });
const clock = window.setInterval(() => { now.value = new Date(); }, 60_000);
onBeforeUnmount(() => window.clearInterval(clock));
watch(() => [props.tripId, props.lat, props.lon, props.start, props.end], () => {
  rows.value = [];
  climate.value = null;
  climatePlace.value = null;
  hint.value = null;
  stale.value = false;
  error.value = null;
  loading.value = true;
  void load();
});
useReloadOnSync(() => { void load(); });

const dayLabel = (iso: string) => {
  const d = new Date(`${iso}T12:00:00`);
  return d.toLocaleDateString('de-DE', { weekday: 'short', day: '2-digit', month: '2-digit' });
};
const temp = (n: number | null) => (n == null ? '–' : formatTemp(n));
/** Namen der Unterkünfte, an denen Tage liegen – als eine Zeile unter der Liste. */
const places = computed(() => [...new Set(rows.value.map((r) => r.place).filter((p): p is string => !!p))].join(', '));
const hasForecast = computed(() => rows.value.some((r) => r.kind === 'forecast'));
/** Beim typischen Wetter zählt der Abruf der Klimawerte, sonst der älteste Abruf der Tageswerte. */
const standAt = computed(() => (climate.value && !hasForecast.value ? climate.value.fetchedAt : fetchedAt.value));
const headline = computed(() => (climate.value && !hasForecast.value ? 'Typisches Wetter' : 'Wetter je Reisetag'));
</script>

<template>
  <div v-if="rows.length || loading || error">
    <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">{{ headline }}<InfoTip term="weather" /></p>

    <p v-if="loading && !rows.length" class="row-sub px-4">Lade Wetter …</p>

    <div v-else-if="error && !rows.length" class="card p-4">
      <p class="row-sub">{{ error }}</p>
      <button type="button" class="btn btn-tinted mt-3" @click="load(true)">Erneut versuchen</button>
    </div>

    <template v-else>
      <div v-if="rows.length && (hasForecast || !climate)" class="card p-2">
        <ul class="flex gap-1 overflow-x-auto" tabindex="0" aria-label="Wettervorhersage je Reisetag">
          <li v-for="row in rows" :key="row.date" class="flex min-w-[68px] flex-1 flex-col items-center gap-1 rounded-xl px-2 py-3 text-center" :title="dayTitle(row)">
            <span class="row-sub whitespace-nowrap">{{ dayLabel(row.date) }}</span>
            <template v-if="row.kind === 'forecast'">
              <WeatherIcon :kind="describeCode(row.day.code).icon" :label="describeCode(row.day.code).label" :size="32" />
              <span class="num text-[1.0625rem] font-semibold">{{ temp(row.day.maxTempC) }}</span>
              <span class="num row-sub">{{ temp(row.day.minTempC) }}</span>
              <span v-if="(row.day.rainChance ?? 0) >= 30" class="num text-[0.75rem] text-accent">{{ row.day.rainChance }} %</span>
            </template>
            <template v-else>
              <span class="row-sub text-[1.75rem] leading-none" aria-hidden="true">–</span>
              <span class="row-sub text-[0.6875rem] leading-tight">noch keine<br>Vorhersage</span>
            </template>
          </li>
        </ul>
        <p v-if="places" class="row-sub mt-2 px-2">Tage mit Unterkunft zeigen das Wetter dort: {{ places }}</p>
      </div>

      <div v-if="climate" class="card p-5">
        <div class="grid grid-cols-3 gap-4 text-center">
          <div><p class="num text-[1.75rem] font-semibold">{{ temp(climate.avgMaxC) }}</p><p class="row-sub">tagsüber</p></div>
          <div><p class="num text-[1.75rem] font-semibold">{{ temp(climate.avgMinC) }}</p><p class="row-sub">nachts</p></div>
          <div><p class="num text-[1.75rem] font-semibold">{{ climate.rainyDays == null ? '–' : Math.round(climate.rainyDays) }}</p><p class="row-sub">Regentage</p></div>
        </div>
        <p class="row-sub mt-4">Mittel aus den letzten {{ climate.years }} Jahren für denselben Zeitraum{{ climatePlace ? ` in ${climatePlace}` : '' }} – die Vorhersage folgt rund zwei Wochen vor Reisebeginn.</p>
      </div>

      <p v-if="standAt && (rows.length || climate)" class="row-sub mt-2 flex flex-wrap items-center gap-x-2 px-4" aria-live="polite">
        <span>Stand: {{ standLabel(standAt, now) }} ({{ ageLabel(standAt, now) }})</span>
        <button type="button" class="btn btn-tinted" :disabled="refreshing" @click="load(true)">{{ refreshing ? 'Aktualisiert …' : 'Aktualisieren' }}</button>
      </p>
      <p v-if="stale" class="row-sub mt-1 px-4">{{ hint ?? 'Der Wetterdienst antwortet gerade nicht – das ist der zuletzt geladene Stand.' }}</p>
      <p class="row-sub mt-2 px-4">Wetterdaten: <a href="https://open-meteo.com/" class="text-accent underline" target="_blank" rel="noopener">Open-Meteo</a></p>
    </template>
  </div>
</template>
