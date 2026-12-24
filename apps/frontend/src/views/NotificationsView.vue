<script setup lang="ts">
import PageHead from '../components/PageHead.vue';
// Benachrichtigungen (Mehr → Benachrichtigungen): dieses Gerät anmelden, prüfen und abmelden – unabhängig von einer
// Reise. Der Schalter je Reise bleibt unter „Fristen“.
import PushSettings from '../components/PushSettings.vue';
</script>

<template>
  <section>
    <PageHead title="Benachrichtigungen" more="always" />
    <div class="mt-3"><PushSettings /></div>
    <p class="row-sub mt-3 px-4">
      Angemeldete Geräte bekommen Flugänderungen, Fristen und Erinnerungen. Je Reise abschaltbar unter „Fristen“.
    </p>
  </section>
</template>
