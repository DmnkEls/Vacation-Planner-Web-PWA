<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
import RouteLoader from '../components/RouteLoader.vue';
// Fristen über alle Reisen (#22): nach Reise gebündelt, die dringendste zuerst; Häkchen direkt aus der Übersicht,
// wo der Nutzer OWNER oder EDITOR ist. Die Zeile führt in den Bereich der Quelle.
import { computed, onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { api, type DeadlineOverviewDto } from '../api/client';
import { useTripsStore } from '../stores/trips';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { todayIso } from '../lib/format';
import DeadlineList from '../components/DeadlineList.vue';
import InfoTip from '../components/InfoTip.vue';

const store = useTripsStore();
const data = ref<DeadlineOverviewDto | null>(null);
const loadError = ref<string | null>(null);

const today = computed(() => data.value?.today ?? todayIso());
const total = computed(() => data.value?.trips.reduce((n, g) => n + g.deadlines.length, 0) ?? 0);
const missed = computed(() => data.value?.trips.reduce((n, g) => n + g.deadlines.filter((d) => d.status === 'MISSED').length, 0) ?? 0);

async function load() {
  try {
    data.value = await api.listAllDeadlines();
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(() => {
  if (!store.trips.length) store.load();
  load();
});
useReloadOnSync(load);

const titleOf = (tripId: string) => store.trips.find((t) => t.id === tripId)?.title;
const currencyOf = (tripId: string) => store.trips.find((t) => t.id === tripId)?.currency ?? 'EUR';
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" class="lg:hidden" />
    <div class="px-1">
      <h1 class="large-title">Fristen</h1>
      <p class="row-sub mt-1 flex items-center gap-x-1.5">Alles, was bis zu einem Tag erledigt sein muss, über alle Reisen<InfoTip term="deadlines" /></p>
    </div>

    <p v-if="loadError" class="error-text mt-4">{{ loadError }}</p>
    <RouteLoader v-else-if="!data" class="mt-8" />

    <template v-else>
      <div v-if="total" class="card mt-5 p-5" aria-live="polite">
        <p class="text-[1.375rem] font-semibold leading-snug break-words" :class="missed ? 'text-danger' : ''">
          {{ missed ? `${missed} verpasste ${missed === 1 ? 'Frist' : 'Fristen'}` : `${total} ${total === 1 ? 'Frist' : 'Fristen'} im Blick` }}
        </p>
        <p class="row-sub mt-1">
          <template v-if="missed">Hol das Versäumte nach oder setze das Häkchen, wenn es doch passiert ist.</template>
          <template v-else>Die Reise mit der nächsten Frist steht oben.</template>
        </p>
      </div>
      <div v-else class="mt-10 px-6 text-center">
        <p class="text-[1.0625rem] font-medium">Noch keine Fristen</p>
        <p class="row-sub mt-1">Fristen entstehen, wenn du Zahlungen bei den Kosten einträgst, eine Unterkunft buchst oder einen Flug als Strecke anlegst.</p>
      </div>

      <template v-for="g in data.trips" :key="g.tripId">
        <p class="section-label mt-5">
          <RouterLink :to="{ name: 'trip-deadlines', params: { id: g.tripId } }" class="hit-44 text-accent">{{ titleOf(g.tripId) ?? 'Reise' }}</RouterLink>
        </p>
        <DeadlineList
          :deadlines="g.deadlines" :today="today" :currency="currencyOf(g.tripId)" :editable="g.editable"
          empty-text="Noch keine Fristen" @changed="load"
        />
      </template>
    </template>
  </section>
</template>
