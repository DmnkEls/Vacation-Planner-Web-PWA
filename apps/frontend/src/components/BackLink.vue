<script setup lang="ts">
// Zurück zur übergeordneten Seite: Pfeil links neben dem Titel. Wohin er führt, sagt der Name für Vorleseprogramme.
import { RouterLink, type RouteLocationRaw } from 'vue-router';

defineProps<{ to: RouteLocationRaw; label: string }>();
</script>

<template>
  <RouterLink :to="to" class="-ml-4 -mr-2 grid h-11 w-11 shrink-0 place-items-center text-accent active:opacity-60 lg:-ml-3" :aria-label="`Zurück zu ${label}`">
    <svg width="11" height="19" viewBox="0 0 10 17" fill="none" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
  </RouterLink>
</template>
