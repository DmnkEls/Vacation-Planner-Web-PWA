<script setup lang="ts">
// Jahresansicht des Kalenders: eine Zeile je Monat mit Balken für die Reisen. Ein Tipp auf die Zeile öffnet den Monat.
// Die Zeichnung ist für Vorleseprogramme verborgen, jede Zeile hat dafür einen Satz. Die Legende nennt am Handy nur die
// Farben, den Punkt für Feiertage erklärt wie im Monat das Fenster „Zeichen im Kalender“.
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import {
  SPAN_LABELS, isWeekend, monthLabel, monthRange, nameSpots, spansInRange, yearMonths,
  type Span, type SpanKind, type YearMonth,
} from '../lib/calendar';
import { formatDate, formatRange } from '../lib/format';
import { useWide } from '../lib/useWide';

const props = defineProps<{ year: number; spans: Span[]; holidays: Map<string, string>; holidaysUnavailable: boolean; today: string }>();
const emit = defineEmits<{ open: [month: number] }>();

const wide = useWide();
const inYear = computed(() => spansInRange(props.spans, `${props.year}-01-01`, `${props.year}-12-31`));
const months = computed(() => yearMonths(props.year, inYear.value));
const KINDS: SpanKind[] = ['fixed', 'booked', 'reserved', 'idea-preferred', 'idea'];
const legend = computed(() => KINDS.filter((k) => inYear.value.some((s) => s.kind === k)));

const DAY = 100 / 31;
const pos = (from: number, to: number) => ({ left: `${(from - 1) * DAY}%`, width: `${(to - from + 1) * DAY}%` });

/** Breite eines Tages in px. Sie entscheidet nur, ob ein Name in den Balken passt oder daneben steht. */
const list = ref<HTMLElement | null>(null);
const dayWidth = ref(10);
const pen = document.createElement('canvas').getContext?.('2d') ?? null;
let observer: ResizeObserver | undefined;
const measure = () => { dayWidth.value = (list.value?.querySelector('.year-strip')?.clientWidth || 310) / 31; };
onMounted(() => {
  measure();
  if (typeof ResizeObserver === 'undefined' || !list.value) return;
  observer = new ResizeObserver(measure);
  observer.observe(list.value);
});
onBeforeUnmount(() => observer?.disconnect());

function weekends(m: YearMonth) {
  const days = m.days.filter(isWeekend);
  return days.filter((d) => d.weekday === 6 || d.day === 1).map((d) => pos(d.day, Math.min(d.day + (d.weekday === 6 ? 1 : 0), m.days.length)));
}

/** Höhe und Lage in rem: Unter Tageszahlen (Computer) oder Feiertagspunkten (Handy) teilen sich die Balken den Platz. */
function lane(m: YearMonth, index: number) {
  const [top, room, max] = wide.value ? [19, 27, 20] : [9, 32, 18];
  const height = Math.min(max, (room - 2 * (m.lanes - 1)) / m.lanes);
  const first = top + (room - m.lanes * height - 2 * (m.lanes - 1)) / 2;
  return { height, style: { top: `${(first + index * (height + 2)) / 16}rem`, height: `${height / 16}rem`, lineHeight: `${height / 16}rem` } };
}

/** Breite eines Namens in Tagen, samt Abstand. Gemessen in der Schrift der Seite, ohne Canvas (Tests) geschätzt. */
function nameWidth(title: string) {
  const size = parseFloat(getComputedStyle(document.documentElement).fontSize || '16') * (wide.value ? 0.8125 : 0.75);
  if (pen && list.value) pen.font = `600 ${size}px ${getComputedStyle(list.value).fontFamily}`;
  return ((pen?.measureText(title).width ?? title.length * size * 0.55) + 14) / dayWidth.value;
}

/** Namen mit Platz und Farbe; in sehr flachen Balken (ab drei Zeilen) entfallen sie. */
function names(m: YearMonth) {
  return [...nameSpots(m, nameWidth)].flatMap(([s, spot]) => {
    const { height, style } = lane(m, s.lane);
    if (height < 12) return [];
    return [{ span: s.span, class: { in: `year-on-${s.span.kind}`, after: '', before: 'text-right' }[spot.at], style: { ...style, ...pos(spot.from, spot.to) } }];
  });
}

function sentence(m: YearMonth) {
  const { from, to } = monthRange(props.year, m.month);
  const trips = m.segments.map(({ span: s }) => `${s.title}, ${SPAN_LABELS[s.kind]}, ${formatRange(s.start, s.end)}`);
  const free = [...props.holidays].filter(([d]) => d >= from && d <= to).sort().map(([d, n]) => `${n} am ${formatDate(d)}`);
  return [monthLabel(props.year, m.month), trips.join('; ') || 'nichts geplant', ...(free.length ? [`Feiertage: ${free.join(', ')}`] : [])].join('. ');
}
const isNow = (m: YearMonth) => props.today.startsWith(monthRange(props.year, m.month).from.slice(0, 7));
</script>

<template>
  <div>
    <ul ref="list" class="year">
      <li v-for="m in months" :key="m.month">
        <button type="button" class="year-row active:bg-fill" @click="emit('open', m.month)">
          <span class="sr-only">{{ sentence(m) }}</span>
          <span class="year-name" :class="{ 'text-accent': isNow(m) }" aria-hidden="true">{{ monthLabel(year, m.month).slice(0, wide ? -5 : 3) }}</span>
          <span class="year-strip" aria-hidden="true">
            <span v-for="(w, i) in weekends(m)" :key="i" class="year-weekend" :style="w"></span>
            <template v-for="d in m.days" :key="d.date">
              <span v-if="wide" class="year-day" :class="{ 'font-bold text-accent': holidays.has(d.date) }" :style="pos(d.day, d.day)">{{ d.day }}</span>
              <span v-else-if="holidays.has(d.date)" class="year-day" :style="pos(d.day, d.day)"><span class="year-dot"></span></span>
              <span v-if="d.date === today" class="year-today" :style="pos(d.day, d.day)"></span>
            </template>
            <span
              v-for="s in m.segments" :key="`${s.span.tripId}-${s.span.start}`"
              class="year-bar" :class="`year-${s.span.kind}`" :style="{ ...pos(s.from, s.to), ...lane(m, s.lane).style }"
            ></span>
            <span v-for="n in names(m)" :key="`${n.span.tripId}-${n.span.start}-name`" class="year-title" :class="n.class" :style="n.style">{{ n.span.title }}</span>
          </span>
        </button>
      </li>
    </ul>
    <p class="year-legend" aria-hidden="true">
      <span v-for="k in legend" :key="k"><span class="year-bar" :class="`year-${k}`"></span>{{ SPAN_LABELS[k] }}</span>
      <span v-if="holidaysUnavailable">Feiertage gerade nicht erreichbar</span>
      <span v-else-if="wide"><b class="text-accent">1</b>Feiertag</span>
    </p>
    <p v-if="holidaysUnavailable" class="sr-only">Feiertage gerade nicht erreichbar</p>
  </div>
</template>
