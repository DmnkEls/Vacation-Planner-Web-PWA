<script setup lang="ts">
import { computed, ref } from 'vue';
import CalendarSheet from './CalendarSheet.vue';
import { formatDate } from '../lib/format';

/** Ein Feld für einen einzelnen Tag: ein Tipp öffnet den Kalender, ein weiterer Tipp wählt den Tag. */
const props = withDefaults(defineProps<{
  modelValue?: string | null;
  title?: string;
  min?: string;
  max?: string;
  clearable?: boolean;
  variant?: 'row' | 'field';
  placeholder?: string;
  /** Monat, mit dem der Kalender ohne Wert öffnet */
  anchor?: string;
}>(), { modelValue: '', title: 'Datum', min: undefined, max: undefined, clearable: false, variant: 'row', placeholder: 'Auswählen', anchor: undefined });
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const open = ref(false);
const field = ref<HTMLButtonElement | null>(null);
const text = computed(() => (props.modelValue ? formatDate(props.modelValue, true) : props.placeholder));

function apply(v: { start: string }) {
  emit('update:modelValue', v.start);
  open.value = false;
  field.value?.dispatchEvent(new Event('change', { bubbles: true })); // wie ein echtes Eingabefeld (Rückfrage im Sheet)
}
</script>

<template>
  <button
    ref="field" type="button" :aria-label="`${title}: ${text}`" aria-haspopup="dialog"
    class="num min-h-[44px] min-w-0 text-[1.0625rem] outline-none"
    :class="[variant === 'row' ? 'bg-transparent text-right' : 'field w-full text-left', modelValue ? 'text-accent' : 'text-muted']"
    @click="open = true"
  >{{ text }}</button>
  <CalendarSheet
    v-if="open" mode="single" :title="title" :start="modelValue" :min="min" :max="max" :clearable="clearable" :anchor="anchor"
    @apply="apply" @close="open = false"
  />
</template>
