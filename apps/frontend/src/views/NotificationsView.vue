<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
// Benachrichtigungen (Mehr → Benachrichtigungen): dieses Gerät anmelden, prüfen und abmelden – unabhängig von einer
// Reise. Der Schalter je Reise bleibt unter „Fristen“.
import PushSettings from '../components/PushSettings.vue';
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" />
    <h1 class="large-title px-1">Benachrichtigungen</h1>
    <div class="mt-5"><PushSettings /></div>
    <p class="row-sub mt-3 px-4">
      Angemeldete Geräte bekommen Flugänderungen, Fristen und Erinnerungen. Je Reise abschaltbar unter „Fristen“.
    </p>
  </section>
</template>
