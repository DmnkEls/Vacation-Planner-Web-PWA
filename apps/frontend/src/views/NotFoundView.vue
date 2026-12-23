<script setup lang="ts">
import { RouterLink } from 'vue-router';
</script>

<template>
  <section>
    <h1 class="large-title px-1">Seite nicht gefunden</h1>
    <p class="mt-2 px-1 text-[0.9375rem] text-muted">Unter dieser Adresse gibt es nichts. Vielleicht ist der Link alt oder unvollständig.</p>
    <RouterLink :to="{ name: 'trips' }" class="btn btn-primary btn-block mt-5">Zu meinen Reisen</RouterLink>
  </section>
</template>
