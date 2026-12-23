<script setup lang="ts">
// Buchungen eines Bereichs (#114, #155): Bestätigung direkt hier hochladen (PDF, Foto oder Mailtext), den Stand des
// Lesens sehen und Gelesenes prüfen; erst danach steht es in der Reise. Korrigiert wird im jeweiligen Eintrag.
import RouteLoader from './RouteLoader.vue';
import { ref } from 'vue';
import { importTitle, recognizedLine, SOURCE_HINTS } from '../lib/bookingImports';
import { BOOKING_ACCEPT, useBookingImports, type ImportKind } from '../lib/useBookingImports';

const props = defineProps<{ tripId: string; kind: ImportKind; canEdit: boolean }>();
const emit = defineEmits<{ imported: [] }>();

const PAGES: Record<string, string> = { ROUTE: 'routes', STAY: 'accommodation', ACTIVITY: 'activities' };
const PAGE_NAMES: Record<string, string> = { ROUTE: 'Strecken', STAY: 'Unterkunft', ACTIVITY: 'Aktivitäten' };
const target = (kind: string) => `/trips/${props.tripId}/${PAGES[kind] ?? ''}`;

const {
  reviews: shown, reading, failed, checking, elsewhere, problem, sending, sendError, confirming, confirmError,
  uploadPicked, uploadText, dismiss, confirm,
} = useBookingImports({ tripId: props.tripId, kind: props.kind, upload: () => props.canEdit, onImported: () => emit('imported') });

const showText = ref(false);
const text = ref('');
async function sendText() {
  if (!await uploadText(text.value)) return;
  text.value = '';
  showText.value = false;
}
</script>

<template>
  <div v-if="shown.length || canEdit" class="mb-4">
    <template v-if="shown.length">
      <p class="section-label mb-2">{{ shown.length === 1 ? '1 Eintrag zu prüfen' : `${shown.length} Einträge zu prüfen` }}</p>
      <ul class="group" aria-label="Importierte Einträge zu prüfen">
        <li v-for="r in shown" :key="r.itemId" class="row">
          <div class="min-w-0 flex-1">
            <p class="font-medium">{{ r.summary }}</p>
            <p class="row-sub">Importiert. {{ SOURCE_HINTS[r.source] }}</p>
          </div>
          <button v-if="canEdit" type="button" class="btn-plain shrink-0 font-semibold" :disabled="confirming"
                  :aria-label="`${r.summary} bestätigen`" @click="confirm(r)">Bestätigen</button>
        </li>
      </ul>
      <p v-if="confirmError" class="error-text mt-2">{{ confirmError }}</p>
    </template>

    <template v-if="canEdit">
      <ul v-if="reading.length || checking.length || failed.length || elsewhere.length" class="group" :class="{ 'mt-3': shown.length }" aria-live="polite" aria-label="Hochgeladene Bestätigungen">
        <li v-for="i in reading" :key="i.id" class="row">
          <RouteLoader size="sm" :label="`${importTitle(i)} wird ausgewertet – das kann einige Minuten dauern. Du bekommst eine Nachricht, sobald es fertig ist.`" />
        </li>
        <li v-for="i in checking" :key="i.id" class="row">
          <div class="min-w-0 flex-1">
            <p class="truncate font-medium">{{ importTitle(i) }}</p>
            <p class="row-sub">{{ recognizedLine(i) }}</p>
          </div>
          <RouterLink :to="`/import/${i.id}`" class="btn btn-tinted shrink-0" :aria-label="`${importTitle(i)} prüfen`">Prüfen</RouterLink>
        </li>
        <li v-for="i in failed" :key="i.id" class="row">
          <div class="min-w-0 flex-1">
            <p class="font-medium">{{ importTitle(i) }}</p>
            <p class="row-sub">{{ i.message || 'Daraus ließ sich nichts eintragen.' }} Bitte von Hand ergänzen.</p>
          </div>
          <button type="button" class="btn-plain shrink-0" @click="dismiss(i.id)">Ausblenden</button>
        </li>
        <li v-for="e in elsewhere" :key="e.id" class="row">
          <RouterLink :to="target(e.kind)" class="min-w-0 flex-1 font-medium text-accent">
            {{ e.count === 1 ? '1 Eintrag' : `${e.count} Einträge` }} unter {{ PAGE_NAMES[e.kind] }} zu prüfen
          </RouterLink>
        </li>
      </ul>

      <div class="grid grid-cols-[minmax(0,1fr)_auto] gap-2 max-[359px]:grid-cols-1" :class="{ 'mt-3': shown.length || reading.length || checking.length || failed.length || elsewhere.length }">
        <label class="btn btn-plain cursor-pointer whitespace-nowrap text-center text-accent" :class="{ 'pointer-events-none opacity-60': sending }">
          {{ sending ? 'Wird hochgeladen …' : 'Buchung hochladen' }}
          <input type="file" class="sr-only" :accept="BOOKING_ACCEPT" :disabled="sending" @change="uploadPicked" />
        </label>
        <button type="button" class="btn btn-plain whitespace-nowrap text-accent" :aria-expanded="showText" aria-label="Mail-Text einfügen" @click="showText = !showText">Mail-Text</button>
      </div>
      <div v-if="showText" class="mt-2 grid gap-2">
        <textarea v-model="text" rows="5" maxlength="100000" class="field w-full" aria-label="Text der Bestätigung" placeholder="Mail-Text der Bestätigung hier einfügen" />
        <button type="button" class="btn btn-primary" :disabled="sending" @click="sendText">Text auswerten</button>
      </div>
      <p v-if="problem || sendError" class="error-text mt-2">{{ problem || sendError }}</p>
      <p v-else-if="!reading.length" class="row-sub mt-2 px-1">
        PDF, Foto oder Mail-Text – Flug, Bahn, Unterkunft, Tickets und Mietwagen werden erkannt.
      </p>
    </template>
  </div>
</template>
