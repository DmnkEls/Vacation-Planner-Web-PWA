<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
import { onBeforeUnmount, ref } from 'vue';
import { config } from '../config';
import { defaultFetchJson } from '../lib/weather';
import { searchLodgings, type Lodging } from '../lib/lodgings';
import { mockLodgingFetch } from '../mock/mockLodgings';

// Name einer Unterkunft mit Vorschlägen (#150): Tippen sucht passende Hotels, Pensionen, Ferienwohnungen …
// in der Nähe des Reiseziels. Ein Treffer füllt die übrigen Angaben vor; ohne Treffer bleibt der Name als Freitext.
// id, aria-… und Ähnliches gehören ans Eingabefeld, nicht an den Rahmen
defineOptions({ inheritAttrs: false });
const props = defineProps<{ modelValue: string; near?: { latitude: number; longitude: number } | null; autofocus?: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [string]; pick: [Lodging] }>();

const results = ref<Lodging[]>([]);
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
  if (v.trim().length < 3) return;
  timer = setTimeout(async () => {
    const mine = ++seq;
    searching.value = true;
    try {
      const r = await searchLodgings(v, config.mock ? mockLodgingFetch : defaultFetchJson, props.near);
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

function choose(l: Lodging) {
  seq++;
  emit('update:modelValue', l.name);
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
      v-bind="$attrs" :data-autofocus="autofocus ? '' : undefined" :value="modelValue" class="field" placeholder="z. B. Hotel Tivoli Carvoeiro" autocomplete="off"
      role="combobox" :aria-expanded="results.length > 0" aria-autocomplete="list" @input="onInput" @keydown.esc="close"
    />
    <ul v-if="results.length" class="group mt-1" role="listbox" aria-label="Vorschläge für die Unterkunft">
      <li v-for="l in results" :key="l.id">
        <button type="button" class="row w-full text-left active:bg-fill" role="option" @click="choose(l)">
          <span class="min-w-0 flex-1">
            <span class="block font-medium text-accent">{{ l.name }}</span>
            <span class="row-sub block truncate">{{ [l.kind, l.address || l.place].filter(Boolean).join(' · ') }}</span>
          </span>
        </button>
      </li>
    </ul>
    <RouteLoader v-else-if="searching" size="sm" label="Suche Unterkünfte …" class="px-1 py-2" />
    <p v-else-if="nothing" class="row-sub px-1 pt-1">Keine Unterkunft gefunden – einfach selbst ausfüllen.</p>
    <p v-else-if="failed" class="row-sub px-1 pt-1">Suche gerade nicht erreichbar – einfach selbst ausfüllen.</p>
  </div>
</template>
