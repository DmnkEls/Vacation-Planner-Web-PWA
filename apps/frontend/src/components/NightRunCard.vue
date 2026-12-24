<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { api, type NightRunStateDto } from '../api/client';
import InfoTip from './InfoTip.vue';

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
  <li v-if="state?.available" class="row flex-wrap !gap-x-2 !gap-y-0 !py-0">
    <span>Sprachmodell</span>
    <InfoTip term="nightRun" />
    <button type="button" class="btn-plain -mr-2 ml-auto" :disabled="busy" @click="start">Jetzt auswerten</button>
    <p class="row-sub w-full" :class="{ 'pb-2': message }" aria-live="polite">{{ message }}</p>
  </li>
</template>
