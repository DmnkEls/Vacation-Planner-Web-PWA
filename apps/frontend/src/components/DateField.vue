<script setup lang="ts">
import { computed, ref } from 'vue';
import CalendarSheet from './CalendarSheet.vue';
import { formatDate, formatDay } from '../lib/format';

/** Ein Feld für einen einzelnen Tag: ein Tipp öffnet den Kalender, ein weiterer Tipp wählt den Tag. */
defineOptions({ inheritAttrs: false });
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
const text = computed(() => {
  if (!props.modelValue) return props.placeholder;
  return props.variant === 'field' ? formatDay(props.modelValue) : formatDate(props.modelValue, true);
});

function apply(v: { start: string }) {
  emit('update:modelValue', v.start);
  open.value = false;
  field.value?.dispatchEvent(new Event('change', { bubbles: true })); // wie ein echtes Eingabefeld (Rückfrage im Sheet)
}
</script>

<template>
  <button
    v-bind="$attrs" ref="field" type="button" :aria-label="`${title}: ${text}`" aria-haspopup="dialog"
    class="num min-h-[44px] min-w-0 text-[1.0625rem] outline-none"
    :class="[variant === 'row' ? 'bg-transparent text-right' : 'field text-left', !modelValue ? '!text-muted' : variant === 'row' ? 'text-accent' : '']"
    @click="open = true"
  >{{ text }}</button>
  <CalendarSheet
    v-if="open" mode="single" :title="title" :start="modelValue" :min="min" :max="max" :clearable="clearable" :anchor="anchor"
    @apply="apply" @close="open = false"
  />
</template>
