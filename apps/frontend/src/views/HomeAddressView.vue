<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
// Meine Adresse (Mehr → Meine Adresse): nur auf diesem Gerät. Sie startet den Hinflug und ist das Ziel des
// Rückflug-Transfers, wenn sie näher liegt als die Unterkunft. Die Suche fragt nur den Ort ab, keine Hausnummer.
import { ref } from 'vue';
import { searchPlaces, type Place } from '../lib/weather';
import { clearHomeAddress, loadHomeAddress, saveHomeAddress, type HomeAddress } from '../lib/homeAddress';

const home = ref<HomeAddress | null>(loadHomeAddress());
const query = ref('');
const results = ref<Place[]>([]);
const searching = ref(false);
const error = ref<string | null>(null);

async function search() {
  error.value = null;
  searching.value = true;
  try {
    results.value = await searchPlaces(query.value);
    if (!results.value.length) error.value = 'Keinen Ort dazu gefunden. Versuche es mit Stadt und Land.';
  } catch {
    results.value = [];
    error.value = 'Ortssuche gerade nicht verfügbar.';
  } finally {
    searching.value = false;
  }
}

function choose(p: Place) {
  home.value = { label: p.label, latitude: p.latitude, longitude: p.longitude };
  saveHomeAddress(home.value);
  results.value = [];
  query.value = '';
}

function remove() {
  clearHomeAddress();
  home.value = null;
}
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" />
    <h1 class="large-title px-1">Meine Adresse</h1>
    <p class="row-sub mt-2 px-1">Nur auf diesem Gerät gespeichert, nicht auf dem Server.</p>

    <div v-if="home" class="card mt-5">
      <p class="section-label">Aktuell</p>
      <p class="mt-1 font-medium">{{ home.label }}</p>
      <button class="btn btn-plain mt-3 text-accent" @click="remove">Adresse entfernen</button>
    </div>

    <form class="card mt-5" @submit.prevent="search">
      <label for="home-query" class="section-label">{{ home ? 'Andere Adresse suchen' : 'Adresse suchen' }}</label>
      <div class="mt-2 flex gap-2">
        <input id="home-query" v-model="query" class="field min-w-0 flex-1" placeholder="z. B. Bochum, Deutschland" autocomplete="off" />
        <button type="submit" class="btn btn-primary" :disabled="searching || query.trim().length < 2">Suchen</button>
      </div>
      <p v-if="error" class="error-text mt-2">{{ error }}</p>
    </form>

    <ul v-if="results.length" class="group mt-5">
      <li v-for="p in results" :key="`${p.latitude},${p.longitude}`">
        <button class="row w-full text-left active:bg-fill" @click="choose(p)">
          <span class="font-medium">{{ p.label }}</span>
        </button>
      </li>
    </ul>
  </section>
</template>
