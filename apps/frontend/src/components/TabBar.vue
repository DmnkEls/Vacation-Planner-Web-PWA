<script setup lang="ts">
import { computed } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import { TABS, tabFor } from '../lib/tabs';

// Tab-Leiste unten (HIG, #84): die vier Hauptbereiche, immer erreichbar
const route = useRoute();
const active = computed(() => tabFor(route.path));
</script>

<template>
  <nav class="tab-bar fixed inset-x-0 bottom-0 z-20" aria-label="Hauptnavigation">
    <ul class="mx-auto grid h-[49px] max-w-2xl grid-cols-5">
      <li v-for="t in TABS" :key="t.id">
        <RouterLink
          :to="t.to"
          class="tab-item"
          :class="{ active: active === t.id }"
          :aria-current="active === t.id ? 'page' : undefined"
        >
          <svg width="26" height="26" viewBox="0 0 26 26" fill="none" aria-hidden="true">
            <!-- Trips: Koffer -->
            <template v-if="t.id === 'trips'">
              <rect x="3.5" y="8" width="19" height="13" rx="3" stroke="currentColor" stroke-width="1.8" />
              <path d="M9.5 8V6.5A1.5 1.5 0 0 1 11 5h4a1.5 1.5 0 0 1 1.5 1.5V8" stroke="currentColor" stroke-width="1.8" />
            </template>
            <!-- Welt: Weltkarte -->
            <template v-else-if="t.id === 'world'">
              <circle cx="13" cy="13" r="9.5" stroke="currentColor" stroke-width="1.8" />
              <path d="M3.5 13h19M13 3.5c-3 3-3 16 0 19M13 3.5c3 3 3 16 0 19" stroke="currentColor" stroke-width="1.6" />
            </template>
            <!-- Jetzt: laufende Reise -->
            <template v-else-if="t.id === 'now'">
              <circle cx="13" cy="13" r="4" stroke="currentColor" stroke-width="1.8" />
              <path d="M13 3v2.5M13 20.5V23M3 13h2.5M20.5 13H23M6 6l1.8 1.8M18.2 18.2 20 20M6 20l1.8-1.8M18.2 7.8 20 6" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
            </template>
            <!-- Kalender -->
            <template v-else-if="t.id === 'calendar'">
              <rect x="3.5" y="5.5" width="19" height="16" rx="3" stroke="currentColor" stroke-width="1.8" />
              <path d="M3.5 10.5h19M8.5 3.5v4M17.5 3.5v4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
            </template>
            <!-- Mehr: drei Punkte -->
            <template v-else>
              <circle cx="6.5" cy="13" r="2" fill="currentColor" />
              <circle cx="13" cy="13" r="2" fill="currentColor" />
              <circle cx="19.5" cy="13" r="2" fill="currentColor" />
            </template>
          </svg>
          <span>{{ t.label }}</span>
        </RouterLink>
      </li>
    </ul>
  </nav>
</template>
