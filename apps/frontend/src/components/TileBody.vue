<script setup lang="ts">
// Inhalt einer Kachel (`.tile`): Titel, darunter der Stand, rechts das Symbol. Auf sehr schmalen Geräten (320 px)
// fällt das Symbol weg, sonst wären Titel wie „Aktivitäten“ abgeschnitten.
import type { TripSectionName } from '../lib/tripSections';

type TileIcon = TripSectionName | 'weather' | 'savings';

defineProps<{ icon: TileIcon; title: string; text: string; warn?: boolean }>();

const CALENDAR = 'M3 6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM3 10h18M8 2v4M16 2v4';
const ICONS: Record<TileIcon, string> = {
  'trip-activities': CALENDAR,
  'trip-routes': 'M6 21.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM18 7.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM8.5 19H15a3.5 3.5 0 0 0 0-7H9a3.5 3.5 0 0 1 0-7h6.5',
  'trip-accommodation': 'M3 18V6M3 14h18v4M21 14v-2a3 3 0 0 0-3-3h-6v5M7 11.5h.01',
  'trip-map': 'M9 4L3 6v14l6-2 6 2 6-2V4l-6 2zM9 4v14M15 6v14',
  'trip-costs': 'M4 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7zM4 7V6a2 2 0 0 1 2-2h11M17 13.5h.01',
  'trip-deadlines': `${CALENDAR}M9 15l2 2 4-4`,
  'trip-packing': 'M7 21V9a3 3 0 0 1 3-3h4a3 3 0 0 1 3 3v12a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1zM9 6V4h6v2M7 13h10',
  'trip-people': 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM3 21v-1a6 6 0 0 1 12 0v1M16 5a3 3 0 0 1 0 6M21 21v-1a5 5 0 0 0-4-4.9',
  weather: 'M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4',
  savings: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15 9a3.6 3.6 0 1 0 0 6M7.5 11h5M7.5 13h5',
};
</script>

<template>
  <span class="min-w-0 flex-1">
    <span class="block truncate font-semibold">{{ title }}</span>
    <span class="row-sub num block truncate" :class="{ '!text-danger': warn }">{{ text }}</span>
  </span>
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" class="shrink-0 text-accent max-[22rem]:hidden" aria-hidden="true">
    <path :d="ICONS[icon]" />
  </svg>
</template>
