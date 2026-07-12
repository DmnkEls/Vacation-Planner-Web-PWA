<script setup lang="ts">
import { login } from '../auth/keycloak';
</script>

<template>
  <div class="flex flex-col items-center gap-6 py-16 text-center">
    <h2 class="text-2xl font-bold">Willkommen</h2>
    <p class="max-w-md text-slate-600">
      Plane deinen Urlaub – mit Budget, Sparplan und Ausflügen. Bitte melde dich an, um
      deine Trips zu sehen.
    </p>
    <button class="rounded-xl bg-teal-600 px-6 py-3 text-lg text-white" @click="login">
      Mit Keycloak anmelden
    </button>
  </div>
</template>
