<script setup lang="ts">
// Kopf einer Seite in einer Zeile: zurück, Titel, rechts die Knöpfe (Slot). `more`: Seite unter „Mehr“; mit
// `more="phone"` entfällt der Pfeil am Computer, weil die Seite dort in der Seitenleiste steht.
import BackLink from './BackLink.vue';

defineProps<{ title: string; more?: 'phone' | 'always' }>();
</script>

<template>
  <div class="page-head">
    <BackLink v-if="more" to="/more" label="Mehr" :class="{ 'lg:hidden': more === 'phone' }" />
    <h1 class="large-title min-w-0 flex-1"><slot name="title">{{ title }}</slot></h1>
    <slot />
  </div>
</template>
