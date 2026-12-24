<script setup lang="ts">
import { login } from '../auth/keycloak';
import { useAuthStore } from '../stores/auth';

const auth = useAuthStore();
</script>

<template>
  <section class="flex flex-col items-center pt-10 text-center">
    <div class="flex h-20 w-20 items-center justify-center rounded-[22px] bg-accent text-white shadow-lg shadow-accent/30">
      <svg width="40" height="40" viewBox="0 0 24 24" fill="none" aria-hidden="true">
        <path d="M12 2.5c3.6 0 6.5 2.9 6.5 6.5 0 4.6-6.5 12.5-6.5 12.5S5.5 13.6 5.5 9c0-3.6 2.9-6.5 6.5-6.5Z" stroke="currentColor" stroke-width="1.6" />
        <circle cx="12" cy="9" r="2.2" fill="currentColor" />
      </svg>
    </div>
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
