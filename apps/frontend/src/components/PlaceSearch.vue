<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue';
import { config } from '../config';
import { defaultFetchJson, searchPlaces, type Place } from '../lib/weather';
import { mockFetchJson } from '../mock/mockWeather';

// Reiseziel mit Ortssuche: freier Text bleibt möglich; wer einen Treffer antippt, speichert zusätzlich
// Koordinaten (für das Wetter). Tippt man danach weiter, werden die Koordinaten wieder verworfen.
defineProps<{ modelValue: string; located?: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [string]; pick: [Place | null] }>();

const results = ref<Place[]>([]);
const searching = ref(false);
const failed = ref(false);
let timer: ReturnType<typeof setTimeout> | undefined;
let seq = 0;

function onInput(e: Event) {
  const v = (e.target as HTMLInputElement).value;
  emit('update:modelValue', v);
  emit('pick', null);
  clearTimeout(timer);
  results.value = [];
  failed.value = false;
  if (v.trim().length < 2) return;
  timer = setTimeout(async () => {
    const mine = ++seq;
    searching.value = true;
    try {
      const r = await searchPlaces(v, config.mock ? mockFetchJson : defaultFetchJson);
      if (mine === seq) results.value = r;
    } catch {
      if (mine === seq) failed.value = true; // z. B. offline – der Ort bleibt als Text nutzbar
    } finally {
      if (mine === seq) searching.value = false;
    }
  }, 300);
}

function choose(p: Place) {
  seq++;
  emit('update:modelValue', p.label);
  emit('pick', p);
  results.value = [];
}

onBeforeUnmount(() => clearTimeout(timer));
</script>

<template>
  <div>
    <div class="relative">
      <input :value="modelValue" aria-label="Reiseziel" placeholder="Reiseziel" class="field pr-10" autocomplete="off" @input="onInput" />
      <span v-if="located" class="absolute right-4 top-1/2 -translate-y-1/2 text-accent" title="Ort gefunden – Wetter wird angezeigt" aria-label="Ort gefunden">✓</span>
    </div>
    <ul v-if="results.length" class="border-t border-separator" role="listbox" aria-label="Orte">
      <li v-for="p in results" :key="p.label + p.latitude">
        <button type="button" class="row w-full text-left text-accent" role="option" @click="choose(p)">{{ p.label }}</button>
      </li>
    </ul>
    <p v-else-if="searching" class="row-sub px-4 py-2">Suche …</p>
    <p v-else-if="failed" class="row-sub px-4 py-2">Ortssuche gerade nicht erreichbar – der Text wird trotzdem gespeichert.</p>
  </div>
</template>
