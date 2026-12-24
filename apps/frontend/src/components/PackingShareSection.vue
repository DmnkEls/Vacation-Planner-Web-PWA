<script setup lang="ts">
// Packliste per Link teilen (#211): eine Zeile mit dem Stand, dahinter ein Fenster. Nur der Organisator sieht diesen Bereich. Der Link wird nie als Text angezeigt:
// „Teilen“ öffnet das System-Teilen-Menü (WhatsApp, Mail, …); ohne dieses Menü kommt der Link in die Zwischenablage.
// Das Klartext-Token gibt es nur direkt nach dem Erstellen, danach nur noch Datum und Widerruf.
// Wer den Link hat und angemeldet ist, darf mitbearbeiten.
import { computed, onMounted, ref } from 'vue';
import { api, networkOnline, type PackingShareLinkDto } from '../api/client';
import { useAction } from '../lib/useAction';
import RowChevron from './RowChevron.vue';
import Sheet from './Sheet.vue';

const props = defineProps<{ tripId: string }>();
const links = ref<PackingShareLinkDto[]>([]);
const newUrl = ref<string | null>(null);
const notice = ref<string | null>(null);
const act = useAction();
const open = ref(false);
const state = computed(() => (!links.value.length ? 'nicht geteilt' : links.value.length === 1 ? '1 Link' : `${links.value.length} Links`));

function urlFor(token: string) {
  return `${window.location.origin}/packing/shared/${token}`;
}

async function load() {
  links.value = await api.listPackingShareLinks(props.tripId);
}

/** Zufälliger Link-Schlüssel (32 Bytes, Base64-URL) auf dem Gerät – so funktioniert der Link auch offline. */
function newShareToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function create() {
  const token = newShareToken();
  newUrl.value = urlFor(token);
  notice.value = networkOnline.value ? null : 'Offline angelegt. Der Link funktioniert, sobald die Reise wieder synchronisiert ist.';
  await act.run(async () => {
    await api.createPackingShareLink(props.tripId, token);
    await load();
  });
}

async function share() {
  const url = newUrl.value;
  if (!url) return;
  const nav = navigator as Navigator & { share?: (d: ShareData) => Promise<void> };
  if (nav.share) {
    try {
      await nav.share({ title: 'Packliste', text: 'Unsere Packliste. Du kannst mitbearbeiten:', url });
      notice.value = null;
    } catch {
      // Abgebrochen oder nicht erlaubt: nichts zu melden
    }
    return;
  }
  try {
    await navigator.clipboard.writeText(url);
    notice.value = 'Link in die Zwischenablage kopiert.';
  } catch {
    notice.value = 'Teilen ist auf diesem Gerät nicht möglich.';
  }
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
  <button type="button" class="row w-full text-left active:bg-fill" @click="open = true">
    <span class="flex-1">Liste teilen</span>
    <span class="text-[0.9375rem] text-muted">{{ state }}</span>
    <RowChevron />
  </button>
  <Sheet v-if="open" title="Liste teilen" view @close="open = false">
    <p class="mb-3 text-[0.9375rem] text-muted">Wer den Link hat und angemeldet ist, sieht und bearbeitet diese Packliste. Die Reise selbst bleibt verborgen.</p>
    <button type="button" class="btn btn-primary btn-block" :disabled="act.pending.value" @click="create">Link erstellen</button>
    <div v-if="newUrl" class="mt-3">
      <button type="button" class="btn btn-tinted btn-block" @click="share">Teilen</button>
      <p v-if="notice" class="row-sub mt-2 px-1" role="status">{{ notice }}</p>
    </div>
    <ul v-if="links.length" class="group mt-4">
      <li v-for="l in links" :key="l.id" class="row !py-0">
        <span class="flex-1 text-[0.9375rem]">Aktiver Link seit {{ dateText(l.createdAt) }}</span>
        <button type="button" class="btn-plain -mr-2 !text-danger" :disabled="act.pending.value" @click="revoke(l.id)">Widerrufen</button>
      </li>
    </ul>
    <p v-if="act.error.value" class="error-text" role="alert">{{ act.error.value }}</p>
  </Sheet>
</template>
