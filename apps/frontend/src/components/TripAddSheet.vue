<script setup lang="ts">
// „+“ auf der Reise-Übersicht: Buchung hochladen, Mail-Text einfügen oder direkt ins leere Formular eines Bereichs.
import { ref } from 'vue';
import { RouterLink } from 'vue-router';
import { BOOKING_ACCEPT, type BookingImports } from '../lib/useBookingImports';
import RowChevron from './RowChevron.vue';
import Sheet from './Sheet.vue';

const props = defineProps<{ tripId: string; imports: BookingImports }>();
const emit = defineEmits<{ close: [] }>();

const showText = ref(false);
const text = ref('');
/** `neu=1` öffnet dort das leere Formular (lib/useOpenNew.ts). */
const FORMS = [
  { name: 'trip-activities', label: 'Aktivität' },
  { name: 'trip-costs', label: 'Ausgabe' },
  { name: 'trip-routes', label: 'Strecke' },
];

async function pick(e: Event) {
  if (await props.imports.uploadPicked(e)) emit('close');
}
async function sendText() {
  if (await props.imports.uploadText(text.value)) emit('close');
}
</script>

<template>
  <Sheet title="Hinzufügen" @close="emit('close')">
    <div class="group mt-2">
      <label class="row cursor-pointer active:bg-fill has-[:focus-visible]:bg-fill" :class="{ 'pointer-events-none opacity-60': imports.sending }">
        <span class="min-w-0 flex-1">
          <span class="block">{{ imports.sending ? 'Wird hochgeladen …' : 'Buchung hochladen' }}</span>
          <span class="row-sub block">PDF, Foto oder Mail. Flug, Bahn, Unterkunft, Tickets und Mietwagen werden erkannt.</span>
        </span>
        <input type="file" class="sr-only" :accept="BOOKING_ACCEPT" :disabled="imports.sending" @change="pick" />
      </label>
      <button type="button" class="row w-full text-left active:bg-fill" :aria-expanded="showText" @click="showText = !showText">Mail-Text einfügen</button>
      <form v-if="showText" class="p-3" @submit.prevent="sendText">
        <textarea v-model="text" rows="5" maxlength="100000" class="field w-full rounded-xl bg-fill" aria-label="Text der Bestätigung" placeholder="Mail-Text der Bestätigung hier einfügen" />
        <button type="submit" class="btn btn-tinted mt-2 w-full" :disabled="imports.sending">Text auswerten</button>
      </form>
    </div>
    <p v-if="imports.problem || imports.sendError" role="alert" class="error-text !mx-0">{{ imports.problem || imports.sendError }}</p>

    <div class="group mt-4">
      <RouterLink v-for="f in FORMS" :key="f.name" :to="{ name: f.name, params: { id: tripId }, query: { neu: 1 } }" class="row active:bg-fill">
        <span class="flex-1">{{ f.label }}</span><RowChevron />
      </RouterLink>
    </div>
  </Sheet>
</template>
