<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter, RouterLink, RouterView } from 'vue-router';
import { api } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { countdownLabel, formatRange } from '../lib/format';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import type { Place } from '../lib/weather';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const trips = useTripsStore();
const id = computed(() => String(route.params.id));

watch(id, (v) => detail.load(v), { immediate: true });

// Beim Zurückkehren in den Tab neu laden (Änderungen anderer Teilnehmer).
function onVisible() {
  if (document.visibilityState === 'visible') detail.load(id.value);
}
document.addEventListener('visibilitychange', onVisible);
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisible));

useReloadOnSync(() => detail.load(id.value));

const menu = ref(false);
const editing = ref(false);
const deleting = ref(false);
const form = reactive({ title: '', destination: '', startDate: '', endDate: '', latitude: null as number | null, longitude: null as number | null });
function pick(p: Place | null) {
  form.latitude = p?.latitude ?? null;
  form.longitude = p?.longitude ?? null;
}
const edit = useAction();
const publish = useAction();
const del = useAction();

function openEdit() {
  const t = detail.trip;
  if (!t) return;
  Object.assign(form, { title: t.title, destination: t.destination ?? '', startDate: t.startDate ?? '', endDate: t.endDate ?? '', latitude: t.latitude ?? null, longitude: t.longitude ?? null });
  edit.error.value = null;
  menu.value = false;
  editing.value = true;
}
async function saveEdit() {
  const t = detail.trip;
  if (!t) return;
  const updated = await edit.run(() =>
    api.updateTrip(t.id, {
      title: form.title.trim(),
      destination: form.destination.trim() || undefined,
      // PUT ersetzt alles – ohne Ortstreffer (oder ohne Ziel) fallen die Koordinaten weg
      latitude: form.destination.trim() ? form.latitude : null,
      longitude: form.destination.trim() ? form.longitude : null,
      startDate: form.startDate || undefined,
      endDate: form.endDate || undefined,
      paymentTerms: t.paymentTerms,
      version: t.version,
    }),
  );
  if (updated) {
    detail.trip = updated;
    editing.value = false;
    trips.load();
  } else {
    // z. B. Konflikt (jemand war schneller): aktuellen Stand laden, damit man neu ansetzen kann
    await detail.load(id.value);
  }
}
async function doPublish() {
  const t = detail.trip;
  if (!t) return;
  const updated = await publish.run(() => api.publishTrip(t.id));
  if (updated) {
    detail.trip = updated;
    menu.value = false;
    trips.load();
  }
}
async function doDelete() {
  const t = detail.trip;
  if (!t) return;
  const done = await del.run(async () => { await trips.remove(t.id); return true; });
  if (done) router.replace({ name: 'trips' });
}
</script>

<template>
  <section>
    <button class="btn-plain -ml-2 inline-flex items-center gap-1" @click="router.push({ name: 'trips' })">
      <svg width="10" height="17" viewBox="0 0 10 17" fill="none" aria-hidden="true"><path d="M9 1L2 8.5 9 16" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      Trips
    </button>

    <p v-if="detail.error" class="error-text">{{ detail.error }}</p>
    <p v-else-if="!detail.trip" class="row-sub mt-8 text-center">Lade …</p>

    <template v-else>
      <div class="mt-1 flex items-start justify-between gap-3 px-1">
        <div class="min-w-0">
          <h1 class="large-title break-words">{{ detail.trip.title }}</h1>
          <p class="mt-1 text-[0.9375rem] text-muted">
            <span v-if="detail.trip.destination">{{ detail.trip.destination }} · </span>
            <span class="num">{{ formatRange(detail.trip.startDate, detail.trip.endDate) }}</span>
          </p>
          <p class="mt-2 flex flex-wrap gap-2">
            <span class="chip" :class="detail.trip.status === 'PUBLISHED' ? 'chip-accent' : ''">{{ detail.trip.status === 'PUBLISHED' ? 'Aktiv' : 'Entwurf' }}</span>
            <span v-if="countdownLabel(detail.trip.startDate, detail.trip.endDate)" class="chip">{{ countdownLabel(detail.trip.startDate, detail.trip.endDate) }}</span>
            <span v-if="detail.myRole === 'VIEWER'" class="chip">Nur ansehen</span>
          </p>
        </div>
        <button v-if="detail.canEdit" class="btn btn-tinted !min-h-[36px] shrink-0 !px-3" aria-label="Trip-Menü" @click="menu = true">•••</button>
      </div>

      <nav class="seg mt-5" aria-label="Bereiche">
        <RouterLink :to="{ name: 'trip', params: { id } }">Übersicht</RouterLink>
        <RouterLink :to="{ name: 'trip-costs', params: { id } }">Kosten</RouterLink>
        <RouterLink :to="{ name: 'trip-packing', params: { id } }">Packliste</RouterLink>
        <RouterLink :to="{ name: 'trip-people', params: { id } }">Personen</RouterLink>
      </nav>

      <RouterView />
    </template>

    <!-- Menü -->
    <Sheet v-if="menu" title="Trip" @close="menu = false">
      <div class="group mt-2">
        <button class="row w-full text-left text-accent" @click="openEdit">Bearbeiten</button>
        <button v-if="detail.isOwner && detail.trip?.status === 'DRAFT'" class="row w-full text-left text-accent" :disabled="publish.pending.value" @click="doPublish">Veröffentlichen</button>
        <button v-if="detail.isOwner" class="row w-full text-left text-danger" @click="menu = false; deleting = true">Trip löschen</button>
      </div>
      <p v-if="publish.error.value" class="error-text !mx-0">{{ publish.error.value }}</p>
    </Sheet>

    <Sheet v-if="editing" title="Trip bearbeiten" @close="editing = false">
      <form class="mt-2" @submit.prevent="saveEdit">
        <div class="group">
          <input v-model="form.title" aria-label="Titel" placeholder="Titel" class="field" required />
          <PlaceSearch v-model="form.destination" :located="form.latitude !== null" @pick="pick" />
          <label class="row"><span class="flex-1">Von</span>
            <input v-model="form.startDate" type="date" class="num bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
          </label>
          <label class="row"><span class="flex-1">Bis</span>
            <input v-model="form.endDate" type="date" :min="form.startDate" class="num bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
          </label>
        </div>
        <p v-if="edit.error.value" class="error-text !mx-0">{{ edit.error.value }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="edit.pending.value || !form.title.trim()">Sichern</button>
      </form>
    </Sheet>

    <ConfirmSheet
      v-if="deleting"
      title="Trip löschen?"
      message="Der Trip samt Ausgaben, Packliste und Teilnehmern wird für alle gelöscht. Das lässt sich nicht rückgängig machen."
      confirm-label="Endgültig löschen"
      :pending="del.pending.value"
      :error="del.error.value"
      @confirm="doDelete"
      @close="deleting = false"
    />
  </section>
</template>
