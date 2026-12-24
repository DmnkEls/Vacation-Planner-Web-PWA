<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { setupPasskey } from '../auth/keycloak';
import { passkeyPossible } from '../lib/passkey';
import { useAuthStore } from '../stores/auth';
import RowChevron from './RowChevron.vue';

// „Fingerabdruck“ unter „Mehr“: öffnet das Einrichten bei Keycloak. Nur auf Geräten, die das können, und nur mit
// Verbindung – ohne Anmeldung bei Keycloak lässt sich nichts einrichten.
const auth = useAuthStore();
const possible = ref(false);

onMounted(async () => {
  possible.value = !auth.offlineMode && await passkeyPossible();
});
</script>

<template>
  <button v-if="possible" type="button" class="row w-full text-left active:bg-fill" @click="setupPasskey">
    <span class="min-w-0 flex-1">Fingerabdruck</span>
    <RowChevron />
  </button>
</template>
