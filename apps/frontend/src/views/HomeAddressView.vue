<script setup lang="ts">
// Meine Adresse (Mehr → Meine Adresse): nur auf diesem Gerät. Sie startet den Hinflug und ist das Ziel des
// Rückflug-Transfers, wenn sie näher liegt als die Unterkunft. Vorschläge kommen beim Tippen (lib/addressSearch.ts),
// ein Tipp auf einen Vorschlag speichert.
import { computed, nextTick, onBeforeUnmount, ref } from 'vue';
import PageHead from '../components/PageHead.vue';
import RouteLoader from '../components/RouteLoader.vue';
import { config } from '../config';
import { hitNote, MIN_QUERY, searchAddresses, type AddressHit } from '../lib/addressSearch';
import { addressLines, clearHomeAddress, loadHomeAddress, saveHomeAddress, type HomeAddress } from '../lib/homeAddress';
import { offerUndo } from '../lib/undoDelete';
import { defaultFetchJson } from '../lib/weather';
import { mockAddressJson } from '../mock/mockAddresses';

const TYPING_PAUSE_MS = 350;
const RETRY_MS = 1500;

const home = ref<HomeAddress | null>(loadHomeAddress());
const changing = ref(false);
const input = ref<HTMLInputElement | null>(null);
const query = ref('');
const hits = ref<AddressHit[]>([]);
const state = ref<'idle' | 'searching' | 'done' | 'failed'>('idle');
const lines = computed(() => addressLines(home.value?.label ?? ''));

let timer: ReturnType<typeof setTimeout> | undefined;
let run = 0; // Antworten auf ältere Eingaben zählen nicht mehr

function reset() {
  run++;
  clearTimeout(timer);
  hits.value = [];
  state.value = 'idle';
}

function onInput() {
  const last = hits.value;
  reset();
  if (query.value.trim().length < MIN_QUERY) return;
  hits.value = last; // die bisherigen Vorschläge bleiben stehen, bis neue da sind – sonst flackert die Liste
  timer = setTimeout(() => void search(), TYPING_PAUSE_MS);
}

async function search(retry = true) {
  clearTimeout(timer);
  if (query.value.trim().length < MIN_QUERY) return;
  const mine = ++run;
  state.value = 'searching';
  try {
    const found = await searchAddresses(query.value, config.mock ? mockAddressJson : defaultFetchJson);
    if (mine !== run) return;
    hits.value = found;
    state.value = 'done';
  } catch {
    if (mine !== run) return;
    if (retry) {
      // Der Dienst bremst kurz, wenn viele fragen: einmal von selbst wiederholen
      timer = setTimeout(() => void search(false), RETRY_MS);
      return;
    }
    hits.value = [];
    state.value = 'failed';
  }
}

function store(a: HomeAddress | null) {
  if (a) saveHomeAddress(a);
  else clearHomeAddress();
  home.value = a;
}

function choose(hit: AddressHit) {
  store({ label: hit.label, latitude: hit.latitude, longitude: hit.longitude, ...(hit.kind === 'place' ? {} : { exact: true }) });
  close();
}

function remove() {
  const old = home.value;
  store(null);
  if (old) offerUndo('Adresse entfernt', async () => store(old));
}

async function focus() {
  await nextTick();
  input.value?.focus();
}
function change() {
  changing.value = true;
  void focus();
}
function clear() {
  query.value = '';
  reset();
  void focus();
}
function close() {
  changing.value = false;
  query.value = '';
  reset();
}

onBeforeUnmount(reset);
</script>

<template>
  <section>
    <PageHead title="Meine Adresse" more="always" />
    <p class="row-sub px-1">Für die Wege zum Flughafen und nach Hause.</p>

    <template v-if="home && !changing">
      <div class="group mt-3">
        <div class="row">
          <div class="min-w-0 flex-1">
            <p class="break-words font-medium">{{ lines[0] }}</p>
            <p v-if="lines[1]" class="row-sub break-words">{{ lines[1] }}</p>
          </div>
          <span v-if="!home.exact" class="chip shrink-0">nur Ort</span>
          <button type="button" class="btn-plain -mr-2 shrink-0 font-semibold" @click="change">Ändern</button>
        </div>
        <button type="button" class="row w-full border-t border-line text-left text-danger active:bg-fill" @click="remove">Adresse entfernen</button>
      </div>
      <p class="row-sub mt-3 px-1">
        <template v-if="!home.exact">Mit Straße und Hausnummer werden die Wege genauer. </template>Gespeichert nur auf diesem Gerät.
      </p>
    </template>

    <template v-else>
      <form role="search" class="relative mt-3" @submit.prevent="search()">
        <input
          ref="input" v-model="query" class="field !min-h-[50px] !pr-12" aria-label="Adresse suchen" placeholder="Straße, Hausnummer, Ort"
          autocomplete="off" autocapitalize="words" spellcheck="false" enterkeyhint="search" maxlength="200" @input="onInput"
        />
        <button v-if="query" type="button" class="absolute inset-y-0 right-0 flex w-12 items-center justify-center text-muted" aria-label="Eingabe löschen" @click="clear">✕</button>
      </form>

      <ul v-if="hits.length" class="group rows mt-2.5" aria-label="Vorschläge">
        <li v-for="h in hits" :key="h.label">
          <button type="button" class="row w-full text-left active:bg-fill" @click="choose(h)">
            <span class="min-w-0 flex-1">
              <span class="block break-words font-medium">{{ h.line }}</span>
              <span v-if="h.area" class="row-sub block break-words">{{ h.area }}</span>
            </span>
            <span v-if="hitNote(h, query)" class="chip shrink-0">{{ hitNote(h, query) }}</span>
          </button>
        </li>
      </ul>
      <RouteLoader v-else-if="state === 'searching'" size="sm" label="Suche …" class="px-1 pt-3" />
      <p class="row-sub px-1" :class="{ 'mt-3': state === 'failed' || (state === 'done' && !hits.length) }" role="status">
        <template v-if="state === 'failed'">Adresssuche gerade nicht erreichbar. Versuch es gleich noch einmal.</template>
        <template v-else-if="state === 'done' && !hits.length">Keine Adresse gefunden. Prüfe Straße und Ort.</template>
        <span v-else-if="state === 'done'" class="sr-only">{{ hits.length === 1 ? '1 Vorschlag' : `${hits.length} Vorschläge` }}</span>
      </p>
      <p v-if="hits.length && hits.every((h) => h.kind === 'place')" class="row-sub mt-3 px-1">Mit Straße und Hausnummer werden die Wege genauer.</p>

      <p class="row-sub mt-3 px-1">
        Gespeichert wird nur auf diesem Gerät. Zum Suchen geht deine Eingabe an den Adressdienst Photon. Daten ©
        <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer" class="text-accent underline">OpenStreetMap</a>.
      </p>
      <button v-if="home" type="button" class="btn-plain -ml-2 mt-1" @click="close">Abbrechen</button>
    </template>
  </section>
</template>
