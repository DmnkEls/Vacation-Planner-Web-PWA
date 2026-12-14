<script setup lang="ts">
// Transfer vom Ankunftsort zur Unterkunft (#212): Zeiten als Schätzung, Preise nur mit genannter Quelle (derzeit
// keine). Jeder Vorschlag führt zu einem Routenlink – es gibt keine Abfrage bei Fremdseiten.
import { onMounted, ref, watch } from 'vue';
import { api, type TransferOptionDto } from '../api/client';

const props = defineProps<{ fromLat: number; fromLon: number; toLat: number; toLon: number; toName: string }>();
const options = ref<TransferOptionDto[]>([]);
const failed = ref(false);

const LABELS: Record<TransferOptionDto['mode'], string> = { WALK: 'Zu Fuß', TAXI: 'Taxi', TRANSIT: 'Bus oder Bahn' };

async function load() {
  failed.value = false;
  try {
    options.value = await api.transferOptions(props.fromLat, props.fromLon, props.toLat, props.toLon);
  } catch {
    failed.value = true;
  }
}

onMounted(load);
watch(() => [props.fromLat, props.fromLon, props.toLat, props.toLon], load);
</script>

<template>
  <div>
    <p v-if="failed" class="row-sub">Transferoptionen gerade nicht verfügbar.</p>
    <ul v-else class="group">
      <li v-for="o in options" :key="o.mode" class="px-4 py-3">
        <p class="font-medium">{{ LABELS[o.mode] }} · ca. {{ o.minutes }} Min. nach {{ toName }}</p>
        <p class="row-sub mt-0.5">{{ o.note }}</p>
        <a :href="o.mapsUrl" target="_blank" rel="noopener noreferrer" class="mt-1 inline-flex min-h-[44px] items-center text-accent underline">Route planen</a>
      </li>
    </ul>
  </div>
</template>
