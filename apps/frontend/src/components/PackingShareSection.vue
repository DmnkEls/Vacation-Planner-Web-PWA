<script setup lang="ts">
// Packliste per Link teilen (#211). Nur der Organisator sieht diesen Bereich. Der Link erscheint genau einmal
// (Klartext-Token), danach nur noch Datum und Widerruf. Wer den Link hat und angemeldet ist, darf mitbearbeiten.
import { onMounted, ref } from 'vue';
import { api, type PackingShareLinkDto } from '../api/client';
import { useAction } from '../lib/useAction';

const props = defineProps<{ tripId: string }>();
const links = ref<PackingShareLinkDto[]>([]);
const newUrl = ref<string | null>(null);
const copied = ref(false);
const act = useAction();

function urlFor(token: string) {
  return `${window.location.origin}/packing/shared/${token}`;
}

async function load() {
  links.value = await api.listPackingShareLinks(props.tripId);
}

async function create() {
  await act.run(async () => {
    const created = await api.createPackingShareLink(props.tripId);
    newUrl.value = urlFor(created.token);
    copied.value = false;
    await load();
  });
}

async function copy() {
  if (!newUrl.value) return;
  try { await navigator.clipboard.writeText(newUrl.value); copied.value = true; } catch { /* Zwischenablage nicht verfügbar */ }
}

async function revoke(id: string) {
  await act.run(async () => {
    await api.revokePackingShareLink(props.tripId, id);
    await load();
  });
}

function dateText(iso: string) {
  return new Date(iso).toLocaleDateString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

onMounted(() => { load().catch(() => { /* Liste bleibt leer, Fehler ist nicht kritisch */ }); });
</script>

<template>
  <section class="mt-6" aria-label="Packliste teilen">
    <p class="section-label">Teilen</p>
    <div class="group p-4">
      <p class="row-sub mb-3">Wer den Link hat und angemeldet ist, sieht und bearbeitet diese Packliste. Die Reise selbst bleibt verborgen.</p>
      <button type="button" class="btn btn-primary w-full" :disabled="act.pending.value" @click="create">Link erstellen</button>
      <div v-if="newUrl" class="mt-3">
        <p class="row-sub mb-1">Link (wird nur jetzt angezeigt):</p>
        <p class="break-all font-mono text-[0.8125rem]">{{ newUrl }}</p>
        <button type="button" class="btn btn-tinted mt-2 w-full" @click="copy">{{ copied ? 'Kopiert' : 'Link kopieren' }}</button>
      </div>
      <ul v-if="links.length" class="mt-4 divide-y divide-separator">
        <li v-for="l in links" :key="l.id" class="flex items-center justify-between gap-3 py-2">
          <span class="row-sub">Aktiver Link seit {{ dateText(l.createdAt) }}</span>
          <button type="button" class="text-[0.9375rem] font-medium text-danger" :disabled="act.pending.value" @click="revoke(l.id)">Widerrufen</button>
        </li>
      </ul>
      <p v-if="act.error.value" class="mt-2 text-[0.8125rem] text-danger">{{ act.error.value }}</p>
    </div>
  </section>
</template>
