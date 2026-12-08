<script setup lang="ts">
import RouteLoader from '../components/RouteLoader.vue';
import { onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api } from '../api/client';
import { useAction } from '../lib/useAction';

const route = useRoute();
const router = useRouter();
const { pending, error, run } = useAction();

async function join() {
  const res = await run(() => api.acceptInvitation(String(route.params.token)));
  if (res) router.replace({ name: 'trip', params: { id: res.tripId } });
}
onMounted(join);
</script>

<template>
  <section class="mt-16 text-center">
    <template v-if="error">
      <h1 class="text-[1.375rem] font-semibold">Einladung nicht möglich</h1>
      <p class="row-sub mx-auto mt-2 max-w-xs text-[0.9375rem]">{{ error }}</p>
      <button class="btn btn-tinted mt-6" @click="router.replace({ name: 'trips' })">Zu meinen Reisen</button>
    </template>
    <RouteLoader v-else-if="pending" size="sm" label="Einladung wird eingelöst …" />
  </section>
</template>
