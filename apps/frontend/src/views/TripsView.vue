<script setup lang="ts">
import { onMounted, reactive } from 'vue';
import { useRouter } from 'vue-router';
import { useTripsStore } from '../stores/trips';

const store = useTripsStore();
const router = useRouter();

const form = reactive({ title: '', destination: '', startDate: '', endDate: '', currency: 'EUR' });

onMounted(() => store.load());

async function createTrip() {
  if (!form.title.trim()) return;
  await store.create({
    title: form.title,
    destination: form.destination || undefined,
    startDate: form.startDate || undefined,
    endDate: form.endDate || undefined,
    currency: form.currency || 'EUR',
  });
  form.title = '';
  form.destination = '';
  form.startDate = '';
  form.endDate = '';
}

function open(id: string) {
  router.push({ name: 'trip', params: { id } });
}
</script>

<template>
  <section class="rounded-2xl bg-white p-4 shadow-sm">
    <h2 class="mb-3 text-lg font-semibold">Neuen Urlaub anlegen</h2>
    <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
      <input v-model="form.title" placeholder="Titel (z.B. Italien 2026)" class="rounded-lg border p-3" />
      <input v-model="form.destination" placeholder="Ziel" class="rounded-lg border p-3" />
      <input v-model="form.startDate" type="date" class="rounded-lg border p-3" />
      <input v-model="form.endDate" type="date" class="rounded-lg border p-3" />
    </div>
    <button class="mt-3 w-full rounded-lg bg-teal-600 py-3 text-white sm:w-auto sm:px-6" @click="createTrip">
      Anlegen
    </button>
  </section>

  <section class="mt-6">
    <h2 class="mb-3 text-lg font-semibold">Deine Trips</h2>
    <p v-if="store.loading" class="text-slate-500">Lade …</p>
    <p v-else-if="store.error" class="text-red-600">{{ store.error }}</p>
    <p v-else-if="store.trips.length === 0" class="text-slate-500">Noch keine Trips.</p>
    <ul v-else class="space-y-2">
      <li
        v-for="t in store.trips"
        :key="t.id"
        class="flex items-center justify-between rounded-xl bg-white p-3 shadow-sm"
      >
        <button class="text-left" @click="open(t.id)">
          <span class="font-medium">{{ t.title }}</span>
          <span class="ml-2 text-sm text-slate-500">{{ t.destination }}</span>
          <span class="ml-2 rounded bg-slate-100 px-2 py-0.5 text-xs">{{ t.status }}</span>
        </button>
        <button class="text-red-500" @click="store.remove(t.id)">✕</button>
      </li>
    </ul>
  </section>
</template>
