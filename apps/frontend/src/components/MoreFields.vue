<script setup lang="ts">
import { inject, onBeforeUnmount, ref, useId } from 'vue';
import RowChevron from './RowChevron.vue';
import { FORM_ERRORS } from '../lib/useFormErrors';

/** Aufklappbarer Teil eines Formulars. Liegt darin ein Feld mit Fehler, öffnet er sich beim Absenden von selbst. */
const props = withDefaults(defineProps<{
  title?: string;
  /** Zweite Zeile: was darin steht */
  sub?: string;
  /** Rechts: der aktuelle Wert */
  value?: string;
  /** Von Anfang an offen, etwa weil beim Bearbeiten schon etwas ausgefüllt ist */
  open?: boolean;
  /** Ohne Zeile zum Aufklappen, Inhalt immer sichtbar */
  always?: boolean;
}>(), { title: 'Weitere Angaben', sub: undefined, value: undefined });

const isOpen = ref(props.open);
const panel = ref<HTMLElement | null>(null);
const id = useId();

const form = inject(FORM_ERRORS, null);
const reveal = (field: HTMLElement) => { if (panel.value?.contains(field)) isOpen.value = true; };
form?.panels.add(reveal);
onBeforeUnmount(() => form?.panels.delete(reveal));
</script>

<template>
  <div>
    <button
      v-if="!always" type="button" class="card row w-full text-left active:bg-fill" :aria-expanded="isOpen" :aria-controls="id"
      @click="isOpen = !isOpen"
    >
      <span class="min-w-0 flex-1">
        <span class="block">{{ title }}</span>
        <span v-if="sub" class="row-sub block">{{ sub }}</span>
      </span>
      <span v-if="value" class="num max-w-[60%] shrink-0 text-right text-[0.9375rem] text-muted">{{ value }}</span>
      <RowChevron class="transition-transform" :class="{ 'rotate-90': isOpen }" />
    </button>
    <!-- Bleibt auch zugeklappt da: So findet die Prüfung ein Feld mit Fehler und öffnet den Bereich. -->
    <div v-show="always || isOpen" :id="id" ref="panel" class="grid grid-cols-1 gap-4" :class="{ 'mt-4': !always }"><slot /></div>
  </div>
</template>
