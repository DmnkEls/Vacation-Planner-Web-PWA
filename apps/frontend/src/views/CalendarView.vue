<script setup lang="ts">
import PageHead from '../components/PageHead.vue';
import RouteLoader from '../components/RouteLoader.vue';
import RowChevron from '../components/RowChevron.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import Sheet from '../components/Sheet.vue';
import YearPlanner from '../components/YearPlanner.vue';
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api } from '../api/client';
import { useTripsStore } from '../stores/trips';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { useWide } from '../lib/useWide';
import { formatDate, formatRange, parseIsoDate } from '../lib/format';
import { STATUS_LABELS, statusChipClass } from '../lib/tripStatus';
import {
  SPAN_LABELS, SUBDIVISIONS, WEEKDAYS_SHORT, busyDayCount, freeWorkdayBlocks, initialMonth, isWeekend, monthGrid, monthLabel, monthRange,
  spansOf, spansInRange, spansOnDay, toIso,
  type CalDay, type Span, type SpanKind,
} from '../lib/calendar';

// Kalender über alle Reisen (#17): Ideen als Möglichkeiten, reserviert / festgelegt / gebucht als
// fester Zeitraum, dazu Wochenenden und Feiertage des gewählten Bundeslandes. „Jahr“ zeigt zwölf Monate auf einen Blick.
const store = useTripsStore();
const route = useRoute();
const router = useRouter();
const wide = useWide();

type View = 'monat' | 'jahr';
const VIEWS: { id: View; label: string }[] = [{ id: 'monat', label: 'Monat' }, { id: 'jahr', label: 'Jahr' }];
/** Steht in der Adresse, damit „Zurück“ aus einem Monat oder einer Reise wieder im Jahr landet. */
const view = computed<View>({
  get: () => (route.query.ansicht === 'jahr' ? 'jahr' : 'monat'),
  set: (v) => void router.replace({ query: v === 'jahr' ? { ansicht: v } : {} }),
});

const today = toIso(new Date());
const now = new Date();
const cursor = ref({ year: now.getFullYear(), month: now.getMonth() });
let navigated = false; // erst nach dem ersten Laden zum nächsten Zeitraum springen

const REGION_KEY = 'vp.holidayRegion';
const region = ref(loadRegion());
const holidays = ref<Map<string, string>>(new Map());
const holidaysUnavailable = ref(false);

const grid = computed(() => monthGrid(cursor.value.year, cursor.value.month));
const range = computed(() => monthRange(cursor.value.year, cursor.value.month));
const spans = computed(() => store.trips.flatMap((t) => spansOf(t, today)));
const monthSpans = computed(() => spansInRange(spans.value, range.value.from, range.value.to));
const holidaySet = computed(() => new Set(holidays.value.keys()));
const busyDays = computed(() => busyDayCount(range.value.from, range.value.to, spans.value));
const freeBlocks = computed(() => freeWorkdayBlocks(range.value.from, range.value.to, spans.value, holidaySet.value));
const longestFree = computed(() => freeBlocks.value[0]);
const freeWorkdays = computed(() => freeBlocks.value.reduce((n, b) => n + b.workdays, 0));
/** „20 freie Werktage, 1 Feiertag“ */
const monthLine = computed(() => {
  const n = monthHolidays.value.length;
  const free = `${freeWorkdays.value} ${freeWorkdays.value === 1 ? 'freier Werktag' : 'freie Werktage'}`;
  return holidaysUnavailable.value ? `${free}, Feiertage gerade nicht erreichbar` : `${free}, ${n === 1 ? '1 Feiertag' : `${n || 'keine'} Feiertage`}`;
});
const isCurrentMonth = computed(() => cursor.value.year === now.getFullYear() && cursor.value.month === now.getMonth());
const sheet = ref<'legend' | 'month' | null>(null);
const LEGEND: [SpanKind, string][] = [
  ['idea', 'Möglicher Zeitraum einer Idee'], ['idea-preferred', 'Bevorzugter Zeitraum einer Idee'],
  ['reserved', 'Reserviert'], ['fixed', 'Festgelegt'], ['booked', 'Gebucht'],
];
const monthHolidays = computed(() =>
  [...holidays.value.entries()].filter(([date]) => date >= range.value.from && date <= range.value.to).sort(),
);

function loadRegion(): string {
  try {
    return localStorage.getItem(REGION_KEY) ?? 'nw';
  } catch {
    return 'nw';
  }
}
watch(region, (r) => {
  try {
    localStorage.setItem(REGION_KEY, r);
  } catch {
    /* Speichern nicht möglich – Auswahl gilt nur für diese Sitzung */
  }
});

// Feiertage je Jahr anfragen (das Backend nimmt Zeiträume bis 400 Tage) – Vorjahr, Jahr und Folgejahr,
// damit man über Silvester blättern kann, ohne sofort nachzuladen.
watch(
  [region, () => cursor.value.year],
  async ([r, year]) => {
    holidaysUnavailable.value = false;
    try {
      const years = [year - 1, year, year + 1];
      const lists = await Promise.all(years.map((y) => api.listHolidays(`${y}-01-01`, `${y}-12-31`, r)));
      holidays.value = new Map(lists.flat().map((h) => [h.date, h.name]));
    } catch {
      holidays.value = new Map();
      holidaysUnavailable.value = true;
    }
  },
  { immediate: true },
);

onMounted(async () => {
  await store.load();
  if (!navigated) cursor.value = initialMonth(spans.value, today, now);
});
useReloadOnSync(() => store.load());

/** Einen Monat weiter oder zurück, in der Jahresansicht ein Jahr */
function shift(delta: number) {
  navigated = true;
  const d = new Date(cursor.value.year, cursor.value.month + delta * (view.value === 'jahr' ? 12 : 1), 1);
  cursor.value = { year: d.getFullYear(), month: d.getMonth() };
}
function openMonth(month: number) {
  navigated = true;
  cursor.value = { year: cursor.value.year, month };
  void router.push({ query: {} });
}
function goToday() {
  navigated = true;
  cursor.value = { year: now.getFullYear(), month: now.getMonth() };
}

function daySpans(day: CalDay): Span[] {
  return day.outside ? [] : spansOnDay(spans.value, day.date);
}
function dayClasses(day: CalDay): string[] {
  return [day.outside ? 'outside' : '', isWeekend(day) ? 'weekend' : '', day.date === today ? 'today' : ''].filter(Boolean);
}
function holidayName(day: CalDay): string | undefined {
  return day.outside ? undefined : holidays.value.get(day.date);
}
/** Barrierefreier Zellentext: Datum, Feiertag und was an diesem Tag liegt. */
function dayDescription(day: CalDay): string {
  const parts = [parseIsoDate(day.date).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })];
  const holiday = holidayName(day);
  if (holiday) parts.push(`Feiertag: ${holiday}`);
  for (const s of daySpans(day)) parts.push(`${s.title} (${spanLabel(s.kind)})`);
  return parts.join(', ');
}
function barClass(kind: SpanKind): string {
  return `cal-bar cal-${kind}`;
}
const spanLabel = (kind: SpanKind) => (kind.startsWith('idea') ? `${SPAN_LABELS[kind]}er Zeitraum` : SPAN_LABELS[kind]);
</script>

<template>
  <section>
    <PageHead title="Kalender">
      <template #title><span class="sr-only">Kalender, </span><span aria-live="polite">{{ view === 'jahr' ? cursor.year : monthLabel(cursor.year, cursor.month) }}</span></template>
      <SegmentedTabs v-if="wide" v-model="view" class="w-56" :tabs="VIEWS" label="Ansicht" prefix="calendar" />
      <button type="button" class="btn-round text-[1.375rem] leading-none" :aria-label="view === 'jahr' ? 'Vorheriges Jahr' : 'Vorheriger Monat'" @click="shift(-1)">‹</button>
      <button type="button" class="btn-round text-[1.375rem] leading-none" :aria-label="view === 'jahr' ? 'Nächstes Jahr' : 'Nächster Monat'" @click="shift(1)">›</button>
      <button type="button" class="btn-round italic" aria-label="Zeichen im Kalender" @click="sheet = 'legend'">i</button>
    </PageHead>
    <SegmentedTabs v-if="!wide" v-model="view" class="mt-1" :tabs="VIEWS" label="Ansicht" prefix="calendar" />

    <p v-if="store.error" class="error-text">{{ store.error }}</p>
    <RouteLoader v-else-if="store.loading && !store.trips.length" class="mt-8" />

    <div v-else-if="view === 'jahr'" id="calendar-panel" role="tabpanel" aria-labelledby="calendar-tab-jahr" class="mt-2 lg:mt-3.5">
      <YearPlanner
        :year="cursor.year" :spans="spans" :holidays="holidays" :holidays-unavailable="holidaysUnavailable" :today="today" @open="openMonth"
      />
    </div>

    <!-- Am Computer bleibt der Monat so schmal wie andere Listen, nur das Jahr nutzt die ganze Breite -->
    <div v-else id="calendar-panel" role="tabpanel" aria-labelledby="calendar-tab-monat" class="lg:mx-auto lg:max-w-2xl">
      <table class="cal mt-1" :class="{ 'cal-six': grid.length > 5 }" aria-describedby="cal-hint">
        <thead>
          <tr>
            <th v-for="w in WEEKDAYS_SHORT" :key="w" scope="col">{{ w }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(week, wi) in grid" :key="wi">
            <td v-for="day in week" :key="day.date" :class="dayClasses(day)">
              <span class="cal-daynum">{{ day.day }}</span>
              <span v-if="holidayName(day)" class="cal-holiday" aria-hidden="true"></span>
              <span v-for="s in daySpans(day).slice(0, 3)" :key="`${s.tripId}-${s.start}`" :class="barClass(s.kind)" aria-hidden="true"></span>
              <span v-if="daySpans(day).length > 3" class="cal-more" aria-hidden="true">+{{ daySpans(day).length - 3 }}</span>
              <span class="sr-only">{{ dayDescription(day) }}</span>
            </td>
          </tr>
        </tbody>
      </table>

      <p id="cal-hint" class="sr-only">Gestrichelt: mögliche Zeiträume einer Idee, der bevorzugte mit Füllung. Hell: reserviert. Voll: festgelegt oder gebucht.</p>

      <!-- Reisen in diesem Monat -->
      <p class="section-label flex items-center justify-between">
        <span>Reisen in diesem Monat</span>
        <button v-if="!isCurrentMonth" type="button" class="btn-plain hit-44 !min-h-0 !px-0 !text-[0.9375rem] font-semibold normal-case tracking-normal" @click="goToday">Heute</button>
      </p>
      <ul v-if="monthSpans.length" class="group">
        <li v-for="s in monthSpans" :key="`${s.tripId}-${s.start}-${s.kind}`">
          <button class="row w-full text-left active:bg-fill" @click="router.push({ name: 'trip', params: { id: s.tripId } })">
            <span class="cal-bar mt-0 w-6 shrink-0" :class="`cal-${s.kind}`" aria-hidden="true"></span>
            <div class="min-w-0 flex-1">
              <p class="truncate font-medium">{{ s.title }}</p>
              <p class="row-sub flex flex-wrap gap-x-1.5">
                <span class="num whitespace-nowrap">{{ formatRange(s.start, s.end) }}</span>
                <span class="whitespace-nowrap">· {{ spanLabel(s.kind) }}</span>
              </p>
            </div>
            <span class="chip shrink-0" :class="statusChipClass(s.status)">{{ STATUS_LABELS[s.status] ?? s.status }}</span>
          </button>
        </li>
      </ul>
      <p v-else class="row-sub px-1">Nichts geplant – ein guter Moment für eine neue Idee.</p>

      <div class="group mt-3">
        <button type="button" class="row w-full text-left active:bg-fill" @click="sheet = 'month'">
          <span class="min-w-0 flex-1">
            <span class="block">Frei und Feiertage</span>
            <span class="row-sub block">{{ monthLine }}</span>
          </span>
          <RowChevron />
        </button>
      </div>
    </div>

    <Sheet v-if="sheet === 'legend'" title="Zeichen im Kalender" view @close="sheet = null">
      <ul class="group">
        <li v-for="[kind, label] in LEGEND" :key="kind" class="row"><span :class="barClass(kind)" class="mt-0 w-8 shrink-0" aria-hidden="true"></span>{{ label }}</li>
        <li class="row"><span class="flex w-8 shrink-0 justify-center" aria-hidden="true"><span class="h-1.5 w-1.5 rounded-full bg-[var(--c-accent)]"></span></span>Feiertag</li>
      </ul>
    </Sheet>

    <Sheet v-if="sheet === 'month'" :title="monthLabel(cursor.year, cursor.month)" view @close="sheet = null">
      <div class="group">
        <p class="row">{{ busyDays }} {{ busyDays === 1 ? 'Tag' : 'Tage' }} fest vergeben</p>
        <p v-if="longestFree" class="row flex-wrap gap-x-2 gap-y-1">
          <span>Längster freier Block:</span>
          <span class="num whitespace-nowrap">{{ formatRange(longestFree.start, longestFree.end) }}</span>
          <span class="row-sub whitespace-nowrap">· {{ longestFree.workdays }} {{ longestFree.workdays === 1 ? 'Werktag' : 'Werktage' }} darin</span>
        </p>
        <p v-else class="row">Keine freien Werktage in diesem Monat.</p>
      </div>

      <p class="section-label">Feiertage</p>
      <ul class="group">
        <li v-for="[date, name] in monthHolidays" :key="date" class="row gap-4 !items-start">
          <span class="flex-1">{{ name }}</span><span class="num shrink-0 whitespace-nowrap">{{ formatDate(date, true) }}</span>
        </li>
        <li v-if="!monthHolidays.length" class="row row-sub">{{ holidaysUnavailable ? 'Feiertage sind gerade nicht erreichbar – der Kalender rechnet ohne sie.' : 'Keine in diesem Monat.' }}</li>
        <li class="row !py-0">
          <label for="holiday-region" class="min-w-0 flex-1">Bundesland</label>
          <select id="holiday-region" v-model="region" class="max-w-[60%] shrink-0 bg-transparent text-accent outline-none">
            <option v-for="s in SUBDIVISIONS" :key="s.code" :value="s.code">{{ s.label }}</option>
          </select>
        </li>
      </ul>
    </Sheet>
  </section>
</template>
