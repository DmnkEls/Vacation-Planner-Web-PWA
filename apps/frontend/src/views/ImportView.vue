<script setup lang="ts">
// Buchung importieren (#114): Geteiltes aus dem Eingang (public/sw-share.js) oder von Hand gewählte Datei bzw. Text
// hochladen. Ausgewertet wird im Hintergrund; der Stand steht unten, eine Push-Nachricht meldet das Ergebnis.
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, uploadBooking, type BookingImportDto, type ConfirmPartDto, type TripDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { readShared, removeShared, type SharedItem } from '../lib/shareInbox';
import { anyRunning, cleanParts, fileProblem, hm, importTitle, partsAsRead, SOURCE_HINTS, STATUS_LABELS } from '../lib/bookingImports';
import { formatDate } from '../lib/format';

const route = useRoute();
const shared = ref<SharedItem[]>([]);
const trips = ref<TripDto[]>([]);
const imports = ref<BookingImportDto[]>([]);
const tripId = ref<string>(typeof route.query.trip === 'string' ? route.query.trip : '');
const files = ref<File[]>([]);
const text = ref('');
const problem = ref<string | null>(null);
const sent = ref<string | null>(null);
const act = useAction();
const assignTo = ref<Record<string, string>>({});
// Korrigierte Zeiten je Import; „so gelesen“ braucht keine Eingabe.
const edits = ref<Record<string, ConfirmPartDto[]>>({});
let timer: ReturnType<typeof setInterval> | undefined;

const tripTitle = (id: string | null) => trips.value.find((t) => t.id === id)?.title ?? 'Reise';
const editable = computed(() => trips.value.filter((t) => t.status !== 'ARCHIVED'));

async function loadImports() {
  try {
    imports.value = await api.bookingImports();
    // Eingabefelder für Zeiten, die bestätigt werden müssen, mit den gelesenen Werten vorbelegen.
    for (const i of imports.value) {
      if (i.status === 'NEEDS_CONFIRMATION' && !edits.value[i.id]) edits.value[i.id] = partsAsRead(i.toConfirm);
    }
  } catch {
    // Liste ist Beiwerk – das Hochladen geht auch ohne
  }
}

onMounted(async () => {
  shared.value = await readShared().catch(() => []);
  trips.value = await api.listTrips().catch(() => []);
  await loadImports();
  timer = setInterval(() => { if (anyRunning(imports.value)) void loadImports(); }, 10_000);
});
onUnmounted(() => clearInterval(timer));

function pick(e: Event) {
  const picked = Array.from((e.target as HTMLInputElement).files ?? []);
  const bad = picked.map((f) => fileProblem(f)).find((p) => p);
  problem.value = bad ?? null;
  files.value = bad ? [] : picked;
}

const sendShared = () => act.run(async () => {
  for (const item of shared.value) {
    await uploadBooking(item.kind === 'file'
      ? { file: item.blob, fileName: item.name, tripId: tripId.value || undefined }
      : { text: item.text, tripId: tripId.value || undefined });
    await removeShared(item.key);
  }
  sent.value = 'Angekommen – wird ausgewertet. Du bekommst eine Nachricht, sobald es eingetragen ist.';
  shared.value = [];
  await loadImports();
});

const sendManual = () => act.run(async () => {
  if (!files.value.length && !text.value.trim()) {
    problem.value = 'Wähle eine oder mehrere Dateien oder füge den Text der Bestätigung ein.';
    return;
  }
  // Jede Datei ist ein eigener Import mit eigenem Stand; der Text geht als letzter Eintrag dazu.
  for (const f of files.value) {
    await uploadBooking({ file: f, fileName: f.name, tripId: tripId.value || undefined });
  }
  if (text.value.trim()) {
    await uploadBooking({ text: text.value.trim(), tripId: tripId.value || undefined });
  }
  files.value = [];
  text.value = '';
  sent.value = 'Angekommen – wird ausgewertet. Du bekommst eine Nachricht, sobald es eingetragen ist.';
  await loadImports();
});

const assign = (i: BookingImportDto) => act.run(async () => {
  const target = assignTo.value[i.id];
  if (!target) return;
  await api.assignBookingImport(i.id, target);
  await loadImports();
});

const confirmAsRead = (i: BookingImportDto) => act.run(async () => {
  await api.confirmBookingImport(i.id, partsAsRead(i.toConfirm));
  delete edits.value[i.id];
  await loadImports();
});

// Gescheiterten Import noch einmal auswerten, ohne die Datei erneut hochzuladen (#190)
const retry = (i: BookingImportDto) => act.run(async () => {
  await api.retryBookingImport(i.id);
  await loadImports();
});

const confirmEdited = (i: BookingImportDto) => act.run(async () => {
  await api.confirmBookingImport(i.id, cleanParts(edits.value[i.id] ?? []));
  delete edits.value[i.id];
  await loadImports();
});

const setTime = (i: BookingImportDto, n: number, field: 'departureTime' | 'arrivalTime', value: string) => {
  edits.value[i.id][n][field] = value || null;
};
const setDate = (i: BookingImportDto, n: number, field: 'departureDate' | 'arrivalDate', value: string) => {
  edits.value[i.id][n][field] = value || null;
};
</script>

<template>
  <section>
    <h1 class="large-title px-1">Buchung importieren</h1>
    <p class="row-sub mt-1 px-1">
      Bestätigung für Flug, Bahn, Fähre, Unterkunft, Tickets oder Mietwagen – als PDF, Foto oder Text. Die App trägt
      sie in die passende Reise ein und markiert sie „zu prüfen“. Direkt in einer Reise geht es auch: unter Unterkunft,
      Strecken oder Aktivitäten auf „Buchung hochladen“ tippen.
    </p>

    <p v-if="sent" role="status" class="mt-4 rounded-xl bg-fill px-4 py-2.5 text-[0.9375rem]">{{ sent }}</p>
    <p v-if="act.error.value" class="error-text mt-4">{{ act.error.value }}</p>

    <p class="section-label mb-2 mt-6">Reise</p>
    <div class="group">
      <label class="row">
        <span class="flex-1">Eintragen in</span>
        <select v-model="tripId" class="max-w-[60%] bg-transparent text-right text-accent outline-none" aria-label="Reise">
          <option value="">Automatisch</option>
          <option v-for="t in editable" :key="t.id" :value="t.id">{{ t.title }}</option>
        </select>
      </label>
    </div>

    <template v-if="shared.length">
      <p class="section-label mb-2 mt-6">Geteilt</p>
      <ul class="group">
        <li v-for="s in shared" :key="s.key" class="row">
          <div class="min-w-0 flex-1">
            <p class="truncate font-medium">{{ s.name }}</p>
            <p class="row-sub truncate">{{ s.kind === 'text' ? s.text : s.type }}</p>
          </div>
        </li>
      </ul>
      <button type="button" class="btn btn-primary mt-3 w-full" :disabled="act.pending.value" @click="sendShared">Importieren</button>
    </template>

    <p class="section-label mb-2 mt-6">{{ shared.length ? 'Oder von Hand' : 'Bestätigung' }}</p>
    <div class="group p-3">
      <!-- Eigener Knopf statt des rohen Browserfelds („Choose File – No file chosen“) -->
      <label class="btn btn-tinted block w-full cursor-pointer text-center">
        {{ files.length ? (files.length === 1 ? files[0].name : `${files.length} Dateien gewählt`) : 'PDF, Foto oder Mail wählen' }}
        <input type="file" multiple accept="application/pdf,image/*,text/plain,text/html,.eml,.pdf" class="sr-only" @change="pick" />
      </label>
      <label class="mt-3 block">
        <span class="row-sub">oder Text der Bestätigung</span>
        <textarea v-model="text" rows="5" maxlength="100000" class="field mt-1 w-full" placeholder="Mail-Text hier einfügen" />
      </label>
      <p v-if="problem" class="error-text mt-2">{{ problem }}</p>
      <button type="button" class="btn btn-tinted mt-3 w-full" :disabled="act.pending.value" @click="sendManual">Hochladen</button>
    </div>

    <template v-if="imports.length">
      <p class="section-label mb-2 mt-8">Zuletzt</p>
      <ul class="group" aria-label="Letzte Importe">
        <li v-for="i in imports" :key="i.id" class="row block">
          <div class="flex items-baseline justify-between gap-3">
            <p class="min-w-0 truncate font-medium">{{ importTitle(i) }}</p>
            <span class="row-sub shrink-0">{{ formatDate(i.createdAt.slice(0, 10), true) }}</span>
          </div>
          <p class="row-sub" :class="{ 'text-accent': i.status === 'DONE' }">{{ STATUS_LABELS[i.status] }}</p>
          <ul v-if="i.items.length" class="mt-1 text-[0.9375rem]">
            <li v-for="it in i.items" :key="it.id">{{ it.summary }}</li>
          </ul>
          <p v-if="i.status === 'DONE' && i.source" class="row-sub">{{ SOURCE_HINTS[i.source] }}</p>
          <p v-if="i.message && i.message !== STATUS_LABELS[i.status]" class="row-sub">{{ i.message }}</p>
          <RouterLink v-if="i.status === 'DONE' && i.tripId" :to="`/trips/${i.tripId}`" class="hit-44 mt-1 inline-block text-accent">
            Zu „{{ tripTitle(i.tripId) }}“ und prüfen
          </RouterLink>
          <div v-if="i.status === 'NEEDS_CONFIRMATION'" class="mt-2 grid gap-3">
            <p class="row-sub">Diese Zeiten haben nicht zusammengepasst. Stimmt das so, oder fehlt etwas?</p>
            <fieldset v-for="(c, n) in i.toConfirm" :key="`${c.kind}-${c.index}`" class="grid gap-2">
              <legend class="font-medium">{{ c.label }}</legend>
              <div class="grid grid-cols-2 gap-2">
                <label class="grid min-w-0 gap-1 text-[0.875rem]">Abflug Datum
                  <input type="date" class="field min-w-0" :value="edits[i.id]?.[n]?.departureDate ?? ''"
                    @input="setDate(i, n, 'departureDate', ($event.target as HTMLInputElement).value)" />
                </label>
                <label class="grid min-w-0 gap-1 text-[0.875rem]">Abflug Uhrzeit
                  <input type="time" class="field min-w-0" :value="hm(edits[i.id]?.[n]?.departureTime ?? null)"
                    @input="setTime(i, n, 'departureTime', ($event.target as HTMLInputElement).value)" />
                </label>
                <label class="grid min-w-0 gap-1 text-[0.875rem]">Ankunft Datum
                  <input type="date" class="field min-w-0" :value="edits[i.id]?.[n]?.arrivalDate ?? ''"
                    @input="setDate(i, n, 'arrivalDate', ($event.target as HTMLInputElement).value)" />
                </label>
                <label class="grid min-w-0 gap-1 text-[0.875rem]">Ankunft Uhrzeit
                  <input type="time" class="field min-w-0" :value="hm(edits[i.id]?.[n]?.arrivalTime ?? null)"
                    @input="setTime(i, n, 'arrivalTime', ($event.target as HTMLInputElement).value)" />
                </label>
              </div>
            </fieldset>
            <div class="grid grid-cols-2 gap-2">
              <button type="button" class="btn btn-tinted" :disabled="act.pending.value" @click="confirmAsRead(i)">Stimmt so</button>
              <button type="button" class="btn btn-tinted" :disabled="act.pending.value" @click="confirmEdited(i)">Korrigiert übernehmen</button>
            </div>
          </div>
          <button
            v-if="i.status === 'FAILED' && i.retryable" type="button" class="btn btn-tinted mt-2"
            :disabled="act.pending.value" @click="retry(i)"
          >Nochmal versuchen</button>
          <div v-if="i.status === 'NEEDS_TRIP'" class="mt-2 flex items-center gap-2">
            <select :value="assignTo[i.id] ?? ''" class="field flex-1" :aria-label="`Reise für ${importTitle(i)}`" @change="assignTo[i.id] = ($event.target as HTMLSelectElement).value">
              <option value="" disabled>Reise wählen</option>
              <option v-for="t in editable" :key="t.id" :value="t.id">{{ t.title }}</option>
            </select>
            <button type="button" class="btn btn-tinted shrink-0" :disabled="act.pending.value || !assignTo[i.id]" @click="assign(i)">Eintragen</button>
          </div>
        </li>
      </ul>
    </template>
  </section>
</template>
