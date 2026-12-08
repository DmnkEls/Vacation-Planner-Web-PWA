<script setup lang="ts">
import { computed, ref } from 'vue';
import Sheet from './Sheet.vue';
import { monthGrid, monthLabel, toIso, WEEKDAYS_SHORT } from '../lib/calendar';
import { inSpan, nightsBetween, pickDay, type Range } from '../lib/dateRange';
import { formatDate, parseIsoDate } from '../lib/format';

/**
 * Kalender zum Auswählen eines Tages ({@code mode="single"}) oder eines Zeitraums ({@code mode="range"}).
 * Einzeltag: ein Tipp wählt und schließt. Zeitraum: erster Tipp = Start, zweiter = Ende, danach schließt er von selbst.
 */
const props = withDefaults(defineProps<{
  title: string;
  mode?: 'single' | 'range';
  start?: string | null;
  end?: string | null;
  min?: string;
  max?: string;
  /** Zeitraum: mindestens eine Nacht (Check-out nach Check-in) */
  minOneNight?: boolean;
  /** „Entfernen“ anbieten (Wert ist optional) */
  clearable?: boolean;
  /** Monat, mit dem der Kalender ohne Wert öffnet (Standard: heute) */
  anchor?: string;
}>(), { mode: 'single', start: '', end: '', min: undefined, max: undefined, minOneNight: false, clearable: false, anchor: undefined });

const emit = defineEmits<{ (e: 'apply', value: Range): void; (e: 'close'): void }>();

const today = toIso(new Date());
const draft = ref<Range>({ start: props.start || '', end: props.mode === 'range' ? props.end || '' : '' });
const first = parseIsoDate(draft.value.start || props.anchor || today);
const year = ref(first.getFullYear());
const month = ref(first.getMonth());

const weeks = computed(() => monthGrid(year.value, month.value));
const label = computed(() => monthLabel(year.value, month.value));

function shift(by: number) {
  const d = new Date(year.value, month.value + by, 1);
  year.value = d.getFullYear();
  month.value = d.getMonth();
}
function goToday() {
  const d = new Date();
  year.value = d.getFullYear();
  month.value = d.getMonth();
}

const disabled = (day: string) => (!!props.min && day < props.min) || (!!props.max && day > props.max);

function tap(day: string) {
  if (disabled(day)) return;
  if (props.mode === 'single') {
    emit('apply', { start: day, end: '' });
    return;
  }
  draft.value = pickDay(draft.value, day, !props.minOneNight);
  if (draft.value.end) emit('apply', draft.value);
}

const spoken = (day: string) => parseIsoDate(day).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });

const nights = computed(() => nightsBetween(draft.value.start, draft.value.end));
const hint = computed(() => {
  if (props.mode === 'single') return props.start ? formatDate(props.start, true) : 'Tag wählen';
  if (!draft.value.start) return 'Tippe den ersten Tag';
  if (!draft.value.end) return `${formatDate(draft.value.start, true)} – Tippe den letzten Tag`;
  return `${formatDate(draft.value.start)} – ${formatDate(draft.value.end, true)}`;
});
</script>

<template>
  <Sheet :title="title" @close="emit('close')">
    <p class="row-sub mb-2 min-h-[1.25rem]" role="status" aria-live="polite">{{ hint }}<template v-if="mode === 'range' && nights != null"> · {{ nights }} {{ nights === 1 ? 'Nacht' : 'Nächte' }}</template></p>

    <div class="mb-1 flex items-center justify-between">
      <button type="button" class="btn btn-plain !min-h-[44px] !min-w-[44px] !px-3" aria-label="Vorheriger Monat" @click="shift(-1)">‹</button>
      <h3 class="text-[1.0625rem] font-semibold" aria-live="polite">{{ label }}</h3>
      <button type="button" class="btn btn-plain !min-h-[44px] !min-w-[44px] !px-3" aria-label="Nächster Monat" @click="shift(1)">›</button>
    </div>

    <div class="grid grid-cols-7 text-center text-[0.75rem] text-muted" aria-hidden="true">
      <span v-for="w in WEEKDAYS_SHORT" :key="w" class="py-1">{{ w }}</span>
    </div>
    <div class="grid grid-cols-7" role="group" :aria-label="label">
      <template v-for="week in weeks" :key="week[0].date">
        <button
          v-for="d in week" :key="d.date" type="button"
          :disabled="disabled(d.date)"
          :aria-label="spoken(d.date)"
          :aria-pressed="d.date === draft.start || d.date === draft.end"
          class="relative flex h-11 items-center justify-center text-[1rem] outline-none disabled:opacity-30"
          :class="[
            d.outside ? 'text-muted/60' : '',
            inSpan(d.date, draft.start, draft.end) ? 'bg-[color-mix(in_srgb,var(--c-accent)_16%,transparent)]' : '',
            d.date === draft.start && draft.end ? 'rounded-l-full bg-[color-mix(in_srgb,var(--c-accent)_16%,transparent)]' : '',
            d.date === draft.end && draft.start !== draft.end ? 'rounded-r-full bg-[color-mix(in_srgb,var(--c-accent)_16%,transparent)]' : '',
          ]"
          @click="tap(d.date)"
        >
          <span
            class="num flex h-10 w-10 items-center justify-center rounded-full focus-visible:ring-2 focus-visible:ring-[var(--c-accent)]"
            :class="d.date === draft.start || d.date === draft.end ? 'bg-[var(--c-accent)] font-semibold text-white' : d.date === today ? 'font-semibold text-accent' : ''"
          >{{ d.day }}</span>
        </button>
      </template>
    </div>

    <div class="mt-3 flex items-center justify-between">
      <button type="button" class="btn btn-tinted" @click="goToday">Heute</button>
      <button v-if="clearable && (start || end)" type="button" class="btn btn-tinted" @click="emit('apply', { start: '', end: '' })">Entfernen</button>
    </div>
  </Sheet>
</template>
