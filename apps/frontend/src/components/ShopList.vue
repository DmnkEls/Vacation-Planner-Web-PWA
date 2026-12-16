<script setup lang="ts">
// Supermärkte und Läden in der Nähe der Unterkunft (#219). Dieselbe Quelle und dasselbe Warten wie bei den
// Restaurants: Beim ersten Abruf antwortet das Backend „loading“, dann wird nach retryAfterSeconds neu gefragt.
import { onMounted, onUnmounted, ref, watch } from 'vue';
import { api, type RestaurantItemDto } from '../api/client';
import { formatDistance, shopQuery } from '../lib/restaurants';

const props = defineProps<{ lat: number; lon: number }>();
const items = ref<RestaurantItemDto[]>([]);
const loading = ref(true);
const hint = ref<string | null>(null);
const attribution = ref<string | null>(null);
const failed = ref(false);
let timer: ReturnType<typeof setTimeout> | undefined;

async function load() {
  clearTimeout(timer);
  try {
    const result = await api.findShops(shopQuery(props.lat, props.lon, 1000, false));
    if (result.status === 'loading') {
      timer = setTimeout(load, Math.max(1, result.retryAfterSeconds ?? 3) * 1000);
      return;
    }
    items.value = result.items.slice(0, 8);
    hint.value = result.hint;
    attribution.value = result.source.attribution;
    loading.value = false;
    failed.value = false;
  } catch {
    loading.value = false;
    failed.value = true;
  }
}

onMounted(load);
watch(() => [props.lat, props.lon], load);
onUnmounted(() => clearTimeout(timer));
</script>

<template>
  <section class="mt-5" aria-label="Supermärkte in der Nähe">
    <p class="section-label">Einkaufen in der Nähe</p>
    <div class="group">
      <p v-if="loading" class="row-sub px-4 py-3">Läden werden geladen …</p>
      <p v-else-if="failed" class="row-sub px-4 py-3">Die Läden sind gerade nicht erreichbar.</p>
      <p v-else-if="!items.length" class="row-sub px-4 py-3">Keine Supermärkte oder Läden im Umkreis von 1 km.</p>
      <ul v-else>
        <li v-for="item in items" :key="item.id" class="flex items-center justify-between gap-3 px-4 py-3">
          <span class="min-w-0">
            <span class="block font-medium">{{ item.readableName ?? item.name }}</span>
            <span class="row-sub block">{{ item.kindLabel }} · {{ formatDistance(item.distanceM) }}<template v-if="item.openNow === false"> · geschlossen</template></span>
          </span>
          <a :href="item.mapUrl" target="_blank" rel="noopener noreferrer" class="text-[0.9375rem] font-medium text-accent">Karte</a>
        </li>
      </ul>
    </div>
    <p v-if="hint" class="row-sub mt-2 px-1">{{ hint }}</p>
    <p v-if="attribution" class="row-sub mt-1 px-1">{{ attribution }}</p>
  </section>
</template>
