<script setup lang="ts">
// Zurück zur übergeordneten Seite, oben links wie im Kopf einer Reise.
import { RouterLink, type RouteLocationRaw } from 'vue-router';

defineProps<{ to: RouteLocationRaw; label: string }>();
</script>

<template>
  <RouterLink :to="to" class="btn-plain -ml-2 inline-flex max-w-full items-center gap-2">
    <svg width="10" height="17" viewBox="0 0 10 17" fill="none" class="shrink-0" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
    <span class="truncate">{{ label }}</span>
  </RouterLink>
</template>
