<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { api, type NightRunStateDto } from '../api/client';

// „Jetzt auswerten“ (#46): Nachtläufe zum Ausprobieren sofort starten. Nur sichtbar, wenn ein Sprachmodell läuft.
const state = ref<NightRunStateDto | null>(null);
const message = ref('');
const busy = ref(false);

onMounted(async () => {
  try {
    state.value = await api.nightRunState();
  } catch {
    state.value = null;
  }
});

async function start() {
  busy.value = true;
  try {
    state.value = await api.startNightRun();
    message.value = 'Läuft bis zu 30 Minuten im Hintergrund. Danach Restaurants, Orte oder Packliste neu öffnen.';
  } catch {
    message.value = 'Gerade erst gestartet oder nicht möglich – höchstens einmal je halbe Stunde.';
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <template v-if="state?.available">
    <p class="section-label mb-3 mt-8">Sprachmodell</p>
    <div class="group">
      <button type="button" class="row w-full text-left active:bg-fill" :disabled="busy" @click="start">
        <div class="min-w-0 flex-1">
          <p class="font-medium">Jetzt auswerten</p>
          <p class="row-sub">Speisekarten, Steckbriefe, Verhaltensregeln und Packvorschläge sofort statt heute Nacht</p>
        </div>
      </button>
    </div>
    <p class="row-sub mt-2 px-1" aria-live="polite">{{ message }}</p>
  </template>
</template>
