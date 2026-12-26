<script setup lang="ts">
import { login } from '../auth/keycloak';
import { useAuthStore } from '../stores/auth';

const auth = useAuthStore();
</script>

<template>
  <section class="flex flex-col items-center pt-10 text-center">
    <img src="/favicon.svg" width="80" height="80" alt="" class="rounded-[18px] shadow-lg" />
    <h1 class="large-title mt-6 !text-[clamp(1.75rem,9vw,2.125rem)]">Vacation Planner</h1>
    <p class="mt-3 max-w-sm text-[1.0625rem] leading-snug text-muted">
      Vom Reiseplan bis zum Sparplan. Mit Mitreisenden teilen und Kosten fair aufteilen.
    </p>

    <button class="btn btn-primary mt-8 w-full max-w-xs" @click="login">Anmelden</button>
    <p v-if="auth.initError" role="alert" class="error-text !mx-0 max-w-xs">Der Anmeldedienst ist gerade nicht erreichbar. Bitte versuche es gleich noch einmal.</p>
    <p v-else class="row-sub mt-3">Sicher über Keycloak</p>

    <ul class="group mt-12 w-full text-left">
      <li class="row"><div><p class="font-medium">Reisen teilen</p><p class="row-sub">Einladen, Rollen, gemeinsam planen.</p></div></li>
      <li class="row"><div><p class="font-medium">Sparplan</p><p class="row-sub">Monatsrate bis zur Anzahlung.</p></div></li>
      <li class="row"><div><p class="font-medium">Kosten teilen</p><p class="row-sub">Wer schuldet wem, centgenau.</p></div></li>
    </ul>
  </section>
</template>
