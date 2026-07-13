<script setup lang="ts">
import { onMounted, reactive } from 'vue';
import { useRouter } from 'vue-router';
import { useTripsStore } from '../stores/trips';

const store = useTripsStore();
const router = useRouter();

const form = reactive({ title: '', destination: '', startDate: '', endDate: '' });

onMounted(() => store.load());

async function createTrip() {
  if (!form.title.trim()) return;
  await store.create({
    title: form.title,
    destination: form.destination || undefined,
    startDate: form.startDate || undefined,
    endDate: form.endDate || undefined,
    currency: 'EUR',
  });
  form.title = '';
  form.destination = '';
  form.startDate = '';
  form.endDate = '';
}

function fmt(d?: string) {
  return d ? new Date(d).toLocaleDateString('de-DE', { day: '2-digit', month: 'short' }) : '';
}
</script>

<template>
  <section>
    <div class="flex items-baseline justify-between">
      <h1 class="text-[22px] font-semibold tracking-tight">Deine Trips</h1>
      <span class="text-[12px] text-muted num">{{ store.trips.length }}</span>
    </div>

    <!-- kompakte Eingabe -->
    <form
      class="mt-5 rounded-card border border-line bg-surface p-3"
      @submit.prevent="createTrip"
    >
      <input
        v-model="form.title"
        placeholder="Neuer Trip, z. B. „Portugal 2026“"
        class="w-full rounded-[10px] border border-line bg-canvas px-3 py-2.5 text-[14px] outline-none transition-colors placeholder:text-muted focus:border-accent"
      />
      <div class="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-3">
        <input v-model="form.destination" placeholder="Ziel" class="rounded-[10px] border border-line bg-canvas px-3 py-2 text-[13px] outline-none focus:border-accent" />
        <input v-model="form.startDate" type="date" class="num rounded-[10px] border border-line bg-canvas px-3 py-2 text-[13px] outline-none focus:border-accent" />
        <input v-model="form.endDate" type="date" class="num rounded-[10px] border border-line bg-canvas px-3 py-2 text-[13px] outline-none focus:border-accent" />
      </div>
      <button
        type="submit"
        class="mt-3 rounded-[10px] bg-accent px-4 py-2.5 text-[13px] font-medium text-white transition-colors hover:bg-accent-strong disabled:opacity-40"
        :disabled="!form.title.trim()"
      >
        Anlegen
      </button>
    </form>

    <!-- Status -->
    <p v-if="store.loading" class="mt-6 text-[13px] text-muted">Lade …</p>
    <p v-else-if="store.error" class="mt-6 text-[13px] text-rose-600">{{ store.error }}</p>

    <!-- Empty State -->
    <div
      v-else-if="store.trips.length === 0"
      class="mt-6 rounded-card border border-dashed border-line bg-surface px-6 py-12 text-center"
    >
      <p class="text-[14px] font-medium">Noch keine Trips</p>
      <p class="mx-auto mt-1 max-w-xs text-[13px] text-muted">
        Leg oben deinen ersten Urlaub an – dann erscheint hier dein Sparplan.
      </p>
    </div>

    <!-- Trip-Liste -->
    <ul v-else class="mt-5 divide-y divide-line overflow-hidden rounded-card border border-line bg-surface">
      <li v-for="t in store.trips" :key="t.id">
        <button
          class="flex w-full items-center gap-3 px-4 py-3.5 text-left transition-colors hover:bg-canvas"
          @click="router.push({ name: 'trip', params: { id: t.id } })"
        >
          <div class="min-w-0 flex-1">
            <p class="truncate text-[14px] font-medium">{{ t.title }}</p>
            <p class="mt-0.5 truncate text-[12px] text-muted">
              <span v-if="t.destination">{{ t.destination }} · </span>
              <span class="num">{{ fmt(t.startDate) }}–{{ fmt(t.endDate) }}</span>
            </p>
          </div>
          <span
            class="shrink-0 rounded-full px-2 py-0.5 text-[11px] font-medium"
            :class="t.status === 'PUBLISHED' ? 'bg-accent/10 text-accent' : 'bg-canvas text-muted'"
          >
            {{ t.status === 'PUBLISHED' ? 'aktiv' : 'Entwurf' }}
          </span>
        </button>
      </li>
    </ul>
  </section>
</template>
