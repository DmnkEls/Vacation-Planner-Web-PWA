<script setup lang="ts">
import { computed, ref } from 'vue';
import CalendarSheet from './CalendarSheet.vue';
import { formatRange } from '../lib/format';

/** Ein Feld für „von – bis“: zeigt den Zeitraum, ein Tipp öffnet den Kalender, zwei Tipps wählen ihn. */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  start?: string | null;
  end?: string | null;
  title?: string;
  minOneNight?: boolean;
  clearable?: boolean;
  /** Aussehen: in einer Zeile rechts (Gruppe) oder als Eingabefeld */
  variant?: 'row' | 'field';
}>(), { start: '', end: '', title: 'Zeitraum', minOneNight: false, clearable: false, variant: 'row' });
const emit = defineEmits<{ (e: 'update:start', v: string): void; (e: 'update:end', v: string): void }>();

const open = ref(false);
const field = ref<HTMLButtonElement | null>(null);
const text = computed(() => (props.start || props.end ? formatRange(props.start, props.end) : 'Auswählen'));

function apply(v: { start: string; end: string }) {
  emit('update:start', v.start);
  emit('update:end', v.end);
  open.value = false;
  field.value?.dispatchEvent(new Event('change', { bubbles: true })); // wie ein echtes Eingabefeld (Rückfrage im Sheet)
}
</script>

<template>
  <button
    v-bind="$attrs" ref="field" type="button" :aria-label="`${title}: ${text}`" aria-haspopup="dialog"
    class="num min-h-[44px] min-w-0 text-[1.0625rem] outline-none"
    :class="[variant === 'row' ? 'flex-1 bg-transparent text-right' : 'field text-left', !(start || end) ? '!text-muted' : variant === 'row' ? 'text-accent' : '']"
    @click="open = true"
  >{{ text }}</button>
  <CalendarSheet
    v-if="open" mode="range" :title="title" :start="start" :end="end" :min-one-night="minOneNight" :clearable="clearable"
    @apply="apply" @close="open = false"
  />
</template>
