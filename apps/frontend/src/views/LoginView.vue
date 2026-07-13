<script setup lang="ts">
import { login } from '../auth/keycloak';
</script>

<template>
  <section class="flex flex-col">
    <p class="text-[12px] font-medium uppercase tracking-[0.14em] text-accent">Urlaub planen</p>
    <h1 class="mt-3 text-[28px] font-semibold leading-[1.1] tracking-tight">
      Dein nächster Trip,<br />von der Idee bis zum Sparplan.
    </h1>
    <p class="mt-4 max-w-md text-[15px] leading-relaxed text-muted">
      Trips anlegen, mit Mitreisenden teilen, Budget und Ausflüge festhalten – und
      monatlich entspannt auf die Anzahlung hinarbeiten.
    </p>

    <button
      class="mt-8 inline-flex w-full items-center justify-center rounded-[10px] bg-accent px-5 py-3 text-[14px] font-medium text-white transition-colors hover:bg-accent-strong sm:w-auto sm:px-6"
      @click="login"
    >
      Anmelden
    </button>
    <p class="mt-3 text-[12px] text-muted">Sicher über Keycloak · Demo-User: testuser / test123</p>

    <ul class="mt-12 grid grid-cols-1 gap-px overflow-hidden rounded-card border border-line bg-line sm:grid-cols-3">
      <li class="bg-surface p-4">
        <p class="text-[13px] font-medium">Trips teilen</p>
        <p class="mt-1 text-[12px] text-muted">Einladen, Rollen, gemeinsam planen.</p>
      </li>
      <li class="bg-surface p-4">
        <p class="text-[13px] font-medium">Sparplan</p>
        <p class="mt-1 text-[12px] text-muted">Monatsrate bis zur Anzahlung.</p>
      </li>
      <li class="bg-surface p-4">
        <p class="text-[13px] font-medium">Kosten teilen</p>
        <p class="mt-1 text-[12px] text-muted">Wer schuldet wem – automatisch.</p>
      </li>
    </ul>
  </section>
</template>
