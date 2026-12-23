<script setup lang="ts">
// Packliste per Link teilen (#211). Nur der Organisator sieht diesen Bereich. Der Link wird nie als Text angezeigt:
// „Teilen“ öffnet das System-Teilen-Menü (WhatsApp, Mail, …); ohne dieses Menü kommt der Link in die Zwischenablage.
// Das Klartext-Token gibt es nur direkt nach dem Erstellen, danach nur noch Datum und Widerruf.
// Wer den Link hat und angemeldet ist, darf mitbearbeiten.
import { onMounted, ref } from 'vue';
import { api, networkOnline, type PackingShareLinkDto } from '../api/client';
import { useAction } from '../lib/useAction';

const props = defineProps<{ tripId: string }>();
const links = ref<PackingShareLinkDto[]>([]);
const newUrl = ref<string | null>(null);
const notice = ref<string | null>(null);
const act = useAction();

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
  <section class="mt-6" aria-label="Packliste teilen">
    <p class="section-label">Teilen</p>
    <div class="group p-4">
      <p class="row-sub mb-3">Wer den Link hat und angemeldet ist, sieht und bearbeitet diese Packliste. Die Reise selbst bleibt verborgen.</p>
      <button type="button" class="btn btn-primary w-full" :disabled="act.pending.value" @click="create">Link erstellen</button>
      <div v-if="newUrl" class="mt-3">
        <button type="button" class="btn btn-tinted w-full" @click="share">Teilen</button>
        <p v-if="notice" class="row-sub mt-2 px-1">{{ notice }}</p>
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
