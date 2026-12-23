<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
import { onBeforeUnmount, ref } from 'vue';
import { config } from '../config';
import { defaultFetchJson } from '../lib/weather';
import { searchAddresses, type AddressHit } from '../lib/lodgings';
import { mockLodgingFetch } from '../mock/mockLodgings';

// Adresse mit Vorschlägen (#150): Tippen sucht Straßen und Hausnummern in der Nähe der Unterkunft bzw. des
// Reiseziels. Ohne Treffer bleibt die Adresse als Freitext.
const props = defineProps<{ modelValue: string; near?: { latitude: number; longitude: number } | null; inputId?: string; placeholder?: string; invalid?: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [string]; pick: [AddressHit] }>();

const results = ref<AddressHit[]>([]);
const searching = ref(false);
const failed = ref(false);
const nothing = ref(false);
let timer: ReturnType<typeof setTimeout> | undefined;
let seq = 0;

function onInput(e: Event) {
  const v = (e.target as HTMLInputElement).value;
  emit('update:modelValue', v);
  clearTimeout(timer);
  seq++;
  results.value = [];
  failed.value = false;
  nothing.value = false;
  searching.value = false;
  if (v.trim().length < 4) return;
  timer = setTimeout(async () => {
    const mine = ++seq;
    searching.value = true;
    try {
      const r = await searchAddresses(v, config.mock ? mockLodgingFetch : defaultFetchJson, props.near);
      if (mine === seq) {
        results.value = r;
        nothing.value = r.length === 0;
      }
    } catch {
      if (mine === seq) failed.value = true; // z. B. offline – der Name bleibt als Text nutzbar
    } finally {
      if (mine === seq) searching.value = false;
    }
  }, 350);
}

function choose(l: AddressHit) {
  seq++;
  emit('update:modelValue', l.address);
  emit('pick', l);
  results.value = [];
  nothing.value = false;
}

function close() {
  seq++;
  results.value = [];
  nothing.value = false;
}

onBeforeUnmount(() => clearTimeout(timer));
</script>

<template>
  <div>
    <input
      :id="inputId" :value="modelValue" class="field" :placeholder="placeholder ?? 'z. B. Strandweg 1, Alvor'" autocomplete="off"
      :aria-invalid="invalid || undefined" :aria-describedby="invalid && inputId ? `${inputId}-error` : undefined"
      role="combobox" :aria-expanded="results.length > 0" aria-autocomplete="list" @input="onInput" @keydown.esc="close"
    />
    <ul v-if="results.length" class="group mt-1" role="listbox" aria-label="Vorschläge für die Adresse">
      <li v-for="l in results" :key="l.id">
        <button type="button" class="row w-full text-left active:bg-fill" role="option" @click="choose(l)">
          <span class="min-w-0 flex-1 text-accent">{{ l.address }}</span>
        </button>
      </li>
    </ul>
    <RouteLoader v-else-if="searching" size="sm" label="Suche Adressen …" class="px-1 py-2" />
    <p v-else-if="nothing" class="row-sub px-1 pt-1">Keine passende Adresse gefunden – einfach selbst eintragen.</p>
    <p v-else-if="failed" class="row-sub px-1 pt-1">Suche gerade nicht erreichbar – einfach selbst ausfüllen.</p>
  </div>
</template>
