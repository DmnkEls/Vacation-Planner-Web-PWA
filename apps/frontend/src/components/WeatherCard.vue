<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { api, kv, type AccommodationOptionDto, type ClimateDto, type DailyForecastDto, type EstimatesDto } from '../api/client';
import InfoTip from './InfoTip.vue';
import Sheet from './Sheet.vue';
import WeatherIcon from './WeatherIcon.vue';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { todayIso } from '../lib/format';
import {
  ageLabel, assembleDays, dayTitle, describeCode, formatTemp, missingRanges, oldestFetchedAt, partSummary, PART_LABELS, standLabel,
  tripDayRange, weatherErrorMessage, weatherSegments, weatherSummary, type DayWeather,
} from '../lib/weather';

/** tile: nur eine Kachel mit dem Wichtigsten, die Tage stehen im Fenster dahinter (Reise-Übersicht am Handy). */
const props = defineProps<{ tripId: string; lat: number; lon: number; start?: string; end?: string; tile?: boolean }>();
const open = ref(!props.tile);

/** Was die Karte zeigt; wird offline im Speicher der App gehalten (IndexedDB, mit allen „vp:“-Daten beim Abmelden gelöscht). */
interface Snapshot {
  rows: DayWeather[];
  fetchedAt: string | null;
  climate: ClimateDto | null;
  climatePlace?: string | null;
  savedAt: string;
}

const rows = ref<DayWeather[]>([]);
const estimateYears = ref(0); // aus wie vielen Vorjahren die Schätzungen stammen (#130)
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
  try { return JSON.parse(kv.getItem(cacheKey()) ?? 'null'); } catch { return null; }
}
function saveCache() {
  const snapshot: Snapshot = { rows: rows.value, fetchedAt: fetchedAt.value, climate: climate.value, climatePlace: climatePlace.value, savedAt: new Date().toISOString() };
  try { kv.setItem(cacheKey(), JSON.stringify(snapshot)); } catch { /* Speicher voll – egal */ }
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
    const forecastRows = assembleDays(segments, byKey, range);
    // Tage ohne Vorhersage: Schätzung aus Vorjahren (#130), je Ort ein Abruf über die fehlenden Tage
    const ranges = new Map<string, { lat: number; lon: number; from: string; to: string }>();
    for (const m of missingRanges(segments, forecastRows)) {
      const known = ranges.get(m.segment.key);
      ranges.set(m.segment.key, known
        ? { ...known, from: m.from < known.from ? m.from : known.from, to: m.to > known.to ? m.to : known.to }
        : { lat: m.segment.lat, lon: m.segment.lon, from: m.from, to: m.to });
    }
    const estimates = new Map<string, EstimatesDto>();
    await Promise.all([...ranges].map(async ([key, r]) => {
      try { estimates.set(key, await api.weatherEstimate(r.lat, r.lon, r.from, r.to)); } catch { /* dann bleibt „noch keine Vorhersage“ */ }
    }));
    estimateYears.value = Math.max(0, ...[...estimates.values()].map((e) => e.years));
    rows.value = estimates.size ? assembleDays(segments, byKey, range, estimates) : forecastRows;
    fetchedAt.value = oldestFetchedAt(responses);
    stale.value = responses.some((r) => r.stale);
    hint.value = responses.find((r) => r.stale)?.hint ?? null;
    error.value = null;
    // Liegt keiner der Tage im Vorhersagefenster, zeigen wir das typische Wetter derselben Tage – am Ort, an dem die meisten Tage liegen.
    const main = segments.length ? segments.reduce((best, s) => (length(s) > length(best) ? s : best), segments[0]) : null;
    climatePlace.value = main?.place ?? null;
    climate.value = rows.value.some((r) => r.kind === 'forecast' || r.kind === 'estimate') || !main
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
const hasForecast = computed(() => rows.value.some((r) => r.kind === 'forecast' || r.kind === 'estimate'));
const hasEstimate = computed(() => rows.value.some((r) => r.kind === 'estimate'));
const onlyEstimates = computed(() => hasEstimate.value && !rows.value.some((r) => r.kind === 'forecast'));
/** Beim typischen Wetter zählt der Abruf der Klimawerte, sonst der älteste Abruf der Tageswerte. */
const standAt = computed(() => (climate.value && !hasForecast.value ? climate.value.fetchedAt : fetchedAt.value));
// Tagesabschnitte (#128): ein Tag ist ausgewählt (zuerst der erste mit Vorhersage), darunter morgens/mittags/abends
const selected = ref<string | null>(null);
const selectedRow = computed(() => {
  const withDay = rows.value.filter((r) => r.kind === 'forecast' || r.kind === 'estimate');
  return withDay.find((r) => r.date === selected.value) ?? withDay[0] ?? null;
});
const selectedParts = computed(() => (selectedRow.value ? selectedRow.value.day.parts ?? [] : []));
/** Nur ein Tag übrig: eine Zeile statt der Leiste, denn zum Antippen gibt es nichts. */
const single = computed(() => (rows.value.length === 1 && rows.value[0].kind !== 'none' ? rows.value[0] : null));
const lastTripDay = computed(() => !!single.value && single.value.date === props.end && !!props.start && props.start < single.value.date);
const selectable = computed(() => rows.value.filter((r) => r.kind !== 'none' && r.day.parts?.length).length);
const selectedIsEstimate = computed(() => selectedRow.value?.kind === 'estimate');
const summary = computed(() => weatherSummary(rows.value, climate.value, todayIso()) ?? 'Noch keine Vorhersage');
const headline = computed(() => (climate.value && !hasForecast.value ? 'Typisches Wetter' : onlyEstimates.value ? 'Wetter je Reisetag (Schätzung)' : 'Wetter je Reisetag'));
</script>

<template>
  <div v-if="rows.length || loading || error" :class="{ contents: tile }">
    <button v-if="tile" type="button" class="tile" @click="open = true">
      <span class="block font-semibold">Wetter</span>
      <span class="row-sub num block truncate">{{ rows.length || climate ? summary : loading ? 'wird geladen …' : 'gerade nicht erreichbar' }}</span>
    </button>
    <p v-else class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">{{ headline }}<InfoTip term="weather" /></p>

    <component :is="tile ? Sheet : 'div'" v-if="open" v-bind="tile ? { title: 'Wetter', view: true } : {}" @close="open = false">
      <RouteLoader v-if="loading && !rows.length" size="sm" label="Lade Wetter …" class="px-4" />

      <div v-else-if="error && !rows.length" class="card p-4">
        <p class="row-sub">{{ error }}</p>
        <button type="button" class="btn btn-tinted mt-3" @click="load(true)">Erneut versuchen</button>
      </div>

      <p v-if="tile && (rows.length || climate)" class="row-sub mb-2 flex flex-wrap items-center gap-x-1.5 px-1">{{ headline }}<InfoTip term="weather" /></p>
      <div v-if="rows.length && (hasForecast || !climate)" class="card p-2">
        <div v-if="single" class="flex items-center gap-3 px-2 py-2" :title="dayTitle(single)">
          <p class="min-w-0 flex-1">
            {{ dayLabel(single.date) }}
            <span v-if="lastTripDay" class="row-sub block">Letzter Reisetag</span>
          </p>
          <WeatherIcon v-if="single.day.code != null" :kind="describeCode(single.day.code).icon" :label="describeCode(single.day.code).label" :size="32" />
          <span class="num row-sub">{{ temp(single.day.minTempC) }}</span>
          <span class="num text-[1.0625rem] font-semibold">{{ single.kind === 'estimate' ? 'Ø ' : '' }}{{ temp(single.day.maxTempC) }}</span>
        </div>
        <ul v-else class="flex gap-1 overflow-x-auto" tabindex="0" aria-label="Wettervorhersage je Reisetag">
          <li v-for="row in rows" :key="row.date" class="flex w-[76px] shrink-0">
            <component
              :is="row.kind !== 'none' && row.day.parts?.length ? 'button' : 'div'"
              v-bind="row.kind !== 'none' && row.day.parts?.length ? { type: 'button', 'aria-pressed': selectedRow?.date === row.date } : {}"
              class="relative flex w-full flex-col items-center gap-1 rounded-xl px-2 py-3 text-center"
              :class="[
                selectedRow?.date === row.date && selectedParts.length ? 'bg-fill' : '',
                row.kind === 'estimate' ? 'border border-dashed border-line' : '',
              ]"
              :title="dayTitle(row)"
              @click="row.kind !== 'none' && row.day.parts?.length && (selected = row.date)"
            >
              <span class="row-sub whitespace-nowrap">{{ dayLabel(row.date) }}</span>
              <template v-if="row.kind === 'forecast'">
                <WeatherIcon :kind="describeCode(row.day.code).icon" :label="describeCode(row.day.code).label" :size="32" />
                <span class="num row-sub">{{ temp(row.day.minTempC) }}</span>
                <span v-if="(row.day.rainChance ?? 0) >= 30" class="num text-[0.75rem] text-accent">{{ row.day.rainChance }} %</span>
                <span class="num text-[1.0625rem] font-semibold">{{ temp(row.day.maxTempC) }}</span>
              </template>
              <template v-else-if="row.kind === 'estimate'">
                <span class="sr-only">{{ dayTitle(row) }}</span>
                <span class="opacity-60" aria-hidden="true">
                  <WeatherIcon v-if="row.day.code != null" :kind="describeCode(row.day.code).icon" :label="describeCode(row.day.code).label" :size="32" />
                </span>
                <span class="num text-[1.0625rem] font-semibold text-muted" aria-hidden="true">Ø {{ temp(row.day.maxTempC) }}</span>
                <span class="num row-sub" aria-hidden="true">{{ temp(row.day.minTempC) }}</span>
                <span v-if="(row.day.rainShare ?? 0) >= 30" class="num text-[0.75rem] text-muted" aria-hidden="true">{{ row.day.rainShare }} %</span>
              </template>
              <template v-else>
                <span class="row-sub text-[1.75rem] leading-none" aria-hidden="true">–</span>
                <span class="row-sub text-[0.6875rem] leading-tight">noch keine<br>Vorhersage</span>
              </template>
            </component>
          </li>
        </ul>
        <!-- Morgens, mittags, abends für den gewählten Tag (#128) -->
        <div v-if="selectedRow && selectedParts.length" class="mt-2 border-t border-line px-2 pt-3" aria-live="polite">
          <p v-if="!single || selectedIsEstimate" class="row-sub mb-2">
            {{ dayLabel(selectedRow.date) }}<template v-if="selectedIsEstimate"> · <strong class="font-semibold">Schätzung</strong>, keine Vorhersage</template>
            <template v-if="selectable > 1"> – Tag antippen für andere Tage</template>
          </p>
          <ul class="grid grid-cols-3 gap-2 text-center" :aria-label="`Wetter am ${dayLabel(selectedRow.date)} nach Tageszeit`">
            <li v-for="p in selectedParts" :key="p.part" class="flex flex-col items-center gap-1" :aria-label="partSummary(p, selectedIsEstimate)">
              <span class="row-sub" aria-hidden="true">{{ PART_LABELS[p.part] }}</span>
              <WeatherIcon v-if="p.code != null" :kind="describeCode(p.code).icon" :label="describeCode(p.code).label" :size="28" aria-hidden="true" />
              <span class="num font-semibold" :class="selectedIsEstimate ? 'text-muted' : ''" aria-hidden="true">{{ p.tempC == null ? '–' : `${selectedIsEstimate ? 'Ø ' : ''}${temp(p.tempC)}` }}</span>
              <span v-if="p.rainChance != null" class="num text-[0.75rem]" :class="p.rainChance >= 30 && !selectedIsEstimate ? 'text-accent' : 'text-muted'" aria-hidden="true">{{ p.rainChance }} %</span>
            </li>
          </ul>
        </div>
        <p v-if="hasEstimate" class="row-sub mt-2 px-2">
          <span class="inline-block rounded border border-dashed border-line px-1">Ø</span>
          = Schätzung aus den letzten {{ estimateYears || 3 }} Jahren (derselbe Tag ±3 Tage), keine Vorhersage. Prozent: an so vielen dieser Tage hat es geregnet.
          Die Vorhersage ersetzt die Schätzung rund 16 Tage vorher.
        </p>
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
      <p v-if="rows.length || climate" class="row-sub mt-2 px-4">Wetterdaten: <a href="https://open-meteo.com/" class="text-accent underline" target="_blank" rel="noopener">Open-Meteo</a></p>
    </component>
  </div>
</template>
