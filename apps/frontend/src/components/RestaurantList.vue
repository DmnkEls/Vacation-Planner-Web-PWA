<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { api, type RestaurantDto, type RestaurantItemDto } from '../api/client';
import InfoTip from './InfoTip.vue';
import {
  cuisineOptions, DEFAULT_RESTAURANT_RADIUS, formatDistance, openLabel, openState, restaurantErrorMessage,
  restaurantQuery, restaurantStand, restaurantStatusText, RESTAURANT_RADII, type CuisineOption, type RestaurantFilter,
} from '../lib/restaurants';

// Restaurants in der Nähe (#24): je Unterkunft mit Koordinaten. Die Liste holt das Backend bei OpenStreetMap und
// bewahrt sie einen Tag; beim ersten Mal antwortet es „loading“ – dann fragen wir nach retryAfterSeconds erneut.
// Fällt der Dienst aus, zeigt die Liste nur einen Hinweis, der Rest der Reise bleibt unberührt (ADR-0015).
const props = defineProps<{ lat: number; lon: number }>();

const filter = ref<RestaurantFilter>({ radius: DEFAULT_RESTAURANT_RADIUS, cuisine: null, openOnly: false });
const dto = ref<RestaurantDto | null>(null);
const error = ref<string | null>(null);
let seq = 0; // Antworten zu einem veralteten Filter oder einer anderen Unterkunft verwerfen
let timer: ReturnType<typeof setTimeout> | undefined;

// Küchen stehen schon vor dem ersten Filter bereit: gemerkt aus allen Listen, die diese Unterkunft je geliefert hat
let seenItems: RestaurantItemDto[] = [];
const knownCuisines = ref<CuisineOption[]>([]);

async function load() {
  const mine = ++seq;
  clearTimeout(timer);
  error.value = null;
  try {
    const result = await api.findRestaurants(restaurantQuery(props.lat, props.lon, filter.value));
    if (mine !== seq) return;
    dto.value = result;
    if (result.status === 'loading') {
      timer = setTimeout(load, Math.max(1, result.retryAfterSeconds ?? 3) * 1000);
      return;
    }
    const byId = new Map(seenItems.map((i) => [i.id, i]));
    result.items.forEach((i) => byId.set(i.id, i));
    seenItems = [...byId.values()];
    knownCuisines.value = cuisineOptions(seenItems);
  } catch (e) {
    if (mine !== seq) return;
    dto.value = null;
    error.value = restaurantErrorMessage(e);
  }
}

onMounted(load);
watch(() => [props.lat, props.lon, filter.value.radius, filter.value.cuisine, filter.value.openOnly], load);
onBeforeUnmount(() => {
  seq++;
  clearTimeout(timer);
});

const items = computed(() => dto.value?.items ?? []);
const statusText = computed(() => restaurantStatusText(dto.value));
const stand = computed(() => (dto.value ? restaurantStand(dto.value) : null));
</script>

<template>
  <section class="mt-5" aria-label="Restaurants in der Nähe">
    <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Restaurants in der Nähe<InfoTip term="restaurants" /></p>
    <p class="row-sub">Restaurants, Imbisse und Cafés rund um diese Unterkunft, nach Entfernung sortiert.</p>

    <div class="mt-3 grid grid-cols-2 gap-2">
      <label class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Umkreis</span>
        <select v-model.number="filter.radius" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Umkreis">
          <option v-for="r in RESTAURANT_RADII" :key="r" :value="r">{{ formatDistance(r) }}</option>
        </select>
      </label>
      <label v-if="knownCuisines.length" class="flex min-h-[44px] min-w-0 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
        <span class="shrink-0 text-muted">Küche</span>
        <select v-model="filter.cuisine" class="min-w-0 bg-transparent text-accent outline-none" aria-label="Küche">
          <option :value="null">Alle</option>
          <option v-for="c in knownCuisines" :key="c.code" :value="c.code">{{ c.label }}</option>
        </select>
      </label>
    </div>
    <button
      type="button"
      class="btn btn-block mt-2"
      :class="filter.openOnly ? 'btn-primary' : 'btn-tinted'"
      :aria-pressed="filter.openOnly"
      @click="filter.openOnly = !filter.openOnly"
    ><span v-if="filter.openOnly" aria-hidden="true">✓ </span>Nur jetzt geöffnete</button>

    <p v-if="statusText" class="row-sub mt-3" role="status">{{ statusText }}</p>

    <div v-if="error" class="card mt-3 p-4">
      <p class="error-text">{{ error }}</p>
      <button type="button" class="btn btn-tinted btn-block mt-3" @click="load">Erneut versuchen</button>
    </div>
    <p v-else-if="dto?.status === 'ready' && !items.length" class="row-sub mt-3">
      Nichts Passendes in diesem Umkreis – größeren Umkreis wählen oder den Filter ändern.
    </p>
    <ul v-else-if="items.length" class="mt-3 grid gap-2" aria-label="Gefundene Lokale">
      <li v-for="r in items" :key="r.id" class="card !p-4">
        <div class="flex items-baseline justify-between gap-3">
          <p class="min-w-0 font-semibold">{{ r.name }}</p>
          <span class="num shrink-0 text-muted">{{ formatDistance(r.distanceM) }}</span>
        </div>
        <p class="row-sub">{{ r.kindLabel }}<template v-if="r.cuisineLabel"> · {{ r.cuisineLabel }}</template></p>
        <p class="mt-1 flex flex-wrap items-center gap-1">
          <span class="chip" :class="openState(r) === 'open' ? 'chip-accent' : ''">{{ openLabel(r) }}</span>
          <span v-if="r.openingHours" class="row-sub whitespace-pre-line">{{ r.openingHours }}</span>
        </p>
        <p v-if="r.address" class="row-sub mt-1">{{ r.address }}</p>
        <a
          :href="r.mapUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="mt-1 inline-flex min-h-[44px] items-center text-accent underline"
          :aria-label="`${r.name} auf der Karte öffnen`"
        >Auf der Karte öffnen <span aria-hidden="true">↗</span></a>
      </li>
    </ul>

    <p v-if="dto" class="row-sub mt-2">
      {{ dto.source.attribution }} (<a :href="dto.source.url" target="_blank" rel="noopener noreferrer" class="text-accent underline">{{ dto.source.license }}</a>)<template v-if="stand"> · {{ stand }}</template>
    </p>
  </section>
</template>
