<script setup lang="ts">
// Buchung importieren (#114): Geteiltes aus dem Eingang (public/sw-share.js), gewählte Dateien oder eingefügten Text
// hochladen. Ausgewertet wird im Hintergrund. Die Reise wählt man erst beim Prüfen; Einzelheiten stehen im Fenster.
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import InfoTip from '../components/InfoTip.vue';
import PageHead from '../components/PageHead.vue';
import RowChevron from '../components/RowChevron.vue';
import Sheet from '../components/Sheet.vue';
import { api, uploadBooking, type BookingImportDto, type TripDto } from '../api/client';
import { usePushHealth } from '../composables/usePushHealth';
import { anyRunning, enteredLine, fileProblem, importTitle, isRunning, STATUS_LABELS } from '../lib/bookingImports';
import { formatDate } from '../lib/format';
import { readShared, removeShared, type SharedItem } from '../lib/shareInbox';
import { useAction } from '../lib/useAction';
import { BOOKING_ACCEPT } from '../lib/useBookingImports';

/** So viele Einträge zeigt „Zuletzt“ ohne „Alle anzeigen“. */
const RECENT = 4;

const route = useRoute();
const push = usePushHealth();
const act = useAction();
const shared = ref<SharedItem[]>([]);
const trips = ref<TripDto[]>([]);
const imports = ref<BookingImportDto[]>([]);
/** Die Liste kam mindestens einmal an; erst dann ist „noch nichts importiert“ eine Aussage. */
const loaded = ref(false);
const problem = ref<string | null>(null);
const said = ref('');
const writing = ref(false);
const text = ref('');
const all = ref(false);
const openId = ref<string | null>(null);
let timer: ReturnType<typeof setInterval> | undefined;

const running = computed(() => imports.value.filter((i) => isRunning(i.status)));
const toReview = computed(() => imports.value.filter((i) => i.status === 'NEEDS_REVIEW'));
const recent = computed(() => imports.value.filter((i) => i.status === 'DONE' || i.status === 'FAILED'));
const opened = computed(() => recent.value.find((i) => i.id === openId.value) ?? null);
const tripTitle = (id: string | null) => trips.value.find((t) => t.id === id)?.title ?? null;
const day = (i: BookingImportDto, withYear = false) => formatDate(i.createdAt.slice(0, 10), withYear);
const error = computed(() => problem.value ?? act.error.value);

async function loadImports() {
  try {
    imports.value = await api.bookingImports();
    loaded.value = true;
  } catch {
    // Liste ist Beiwerk – das Hochladen geht auch ohne
  }
}

onMounted(async () => {
  shared.value = await readShared().catch(() => []);
  trips.value = await api.listTrips().catch(() => []);
  await loadImports();
  // Nach dem Eintragen mit Hinweis (z. B. „war schon eingetragen“) steht der Eintrag gleich offen
  if (typeof route.query.eintrag === 'string') openId.value = route.query.eintrag;
  timer = setInterval(() => { if (anyRunning(imports.value)) void loadImports(); }, 10_000);
});
onUnmounted(() => clearInterval(timer));

interface Upload { file?: Blob; fileName?: string; text?: string; sent?: () => Promise<void> }

/** Lädt eins nach dem anderen hoch. Scheitert eins, geht der Rest trotzdem durch, und die Meldung nennt es beim Namen. */
const upload = (list: Upload[]) => act.run(async () => {
  problem.value = null;
  said.value = '';
  const failed: string[] = [];
  let reason = '';
  for (const { sent, ...input } of list) {
    try {
      await uploadBooking(input);
      await sent?.();
    } catch (e) {
      failed.push(input.fileName ?? 'Text');
      reason = (e as Error).message;
    }
  }
  await loadImports();
  if (failed.length < list.length) said.value = 'Angekommen, wird ausgewertet.';
  if (failed.length) throw new Error(list.length > 1 ? `Nicht hochgeladen: ${failed.join(', ')}. ${reason}` : reason);
  return true;
});

async function pick(e: Event) {
  const input = e.target as HTMLInputElement;
  const files = Array.from(input.files ?? []);
  input.value = ''; // dieselbe Datei später noch einmal wählbar
  act.error.value = null;
  const bad = files.find((f) => fileProblem(f));
  problem.value = bad ? `${files.length > 1 ? `${bad.name}: ` : ''}${fileProblem(bad)}` : null;
  if (files.length && !bad) await upload(files.map((file) => ({ file, fileName: file.name })));
}

const sendShared = async () => {
  await upload(shared.value.map((s) => ({
    ...(s.kind === 'file' ? { file: s.blob, fileName: s.name } : { text: s.text }),
    sent: async () => {
      await removeShared(s.key);
      shared.value = shared.value.filter((x) => x.key !== s.key);
    },
  })));
};

/** Eine alte Meldung gehört nicht in das nächste Fenster. */
function clearErrors() {
  problem.value = null;
  act.error.value = null;
}
function write() {
  clearErrors();
  writing.value = true;
}
function show(id: string) {
  clearErrors();
  openId.value = id;
}
async function sendText() {
  if (!(await upload([{ text: text.value.trim() }]))) return;
  text.value = '';
  writing.value = false;
}

// Gescheiterten Import noch einmal auswerten, ohne die Datei erneut hochzuladen (#190)
async function retry(i: BookingImportDto) {
  const done = await act.run(async () => {
    await api.retryBookingImport(i.id);
    await loadImports();
    return true;
  });
  if (done) openId.value = null;
}
</script>

<template>
  <section>
    <!-- Der Text des Info-Kreises braucht eine eigene Zeile unter dem Titel -->
    <PageHead title="Buchung importieren" more="phone" class="flex-wrap"><InfoTip term="bookingImport" /></PageHead>
    <p role="status" class="sr-only">{{ said }}</p>

    <div v-if="shared.length" class="group mt-2.5">
      <ul aria-label="Geteilt" class="divide-y divide-line">
        <li v-for="s in shared" :key="s.key" class="row">
          <div class="min-w-0 flex-1">
            <p class="truncate">{{ s.name }}</p>
            <p class="row-sub truncate">{{ s.kind === 'text' ? s.text : 'Geteilt, noch nicht hochgeladen' }}</p>
          </div>
        </li>
      </ul>
      <div class="!border-t-0 px-3 pb-3">
        <button type="button" class="btn btn-primary btn-block" :disabled="act.pending.value" @click="sendShared">{{ act.pending.value ? 'Wird hochgeladen …' : 'Importieren' }}</button>
      </div>
    </div>

    <div class="mt-2.5 grid grid-cols-2 gap-2">
      <!-- Eigener Knopf statt des rohen Browserfelds („Choose File – No file chosen“) -->
      <label class="btn cursor-pointer !px-2 text-center has-[:focus-visible]:outline-3 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent" :class="[shared.length ? 'btn-tinted' : 'btn-primary', { 'pointer-events-none opacity-60': act.pending.value }]">
        {{ act.pending.value && !shared.length ? 'Lädt hoch …' : 'Datei wählen' }}
        <input type="file" multiple :accept="BOOKING_ACCEPT" :disabled="act.pending.value" class="sr-only" @change="pick" />
      </label>
      <button type="button" class="btn btn-tinted !px-2" :disabled="act.pending.value" @click="write">Text einfügen</button>
    </div>
    <p class="row-sub mt-2 px-1">PDF, Foto oder Mail, bis 10 MB</p>
    <p v-if="error && !writing && !opened" role="alert" class="error-text !mx-1">{{ error }}</p>

    <template v-if="running.length">
      <h2 class="section-label">Wird ausgewertet</h2>
      <ul class="group" aria-label="Wird ausgewertet">
        <li v-for="i in running" :key="i.id" class="row">
          <span class="h-5 w-5 shrink-0 animate-spin rounded-full border-[2.5px] border-fill border-t-accent motion-reduce:animate-none" aria-hidden="true"></span>
          <div class="min-w-0 flex-1">
            <p class="truncate">{{ importTitle(i) }}</p>
            <p class="row-sub">{{ STATUS_LABELS[i.status] }}</p>
          </div>
        </li>
      </ul>
      <p class="row-sub mt-2 px-1">{{ push.state.value === 'on' ? 'Du bekommst eine Nachricht, sobald du prüfen kannst.' : 'Danach steht es unter „Zu prüfen“.' }}</p>
    </template>

    <template v-if="toReview.length">
      <h2 class="section-label">Zu prüfen</h2>
      <ul class="group" aria-label="Zu prüfen">
        <li v-for="i in toReview" :key="i.id">
          <RouterLink :to="`/import/${i.id}`" class="row active:bg-fill">
            <span class="min-w-0 flex-1">
              <span class="block truncate">{{ importTitle(i) }}</span>
              <span class="row-sub block truncate">{{ i.recognized ? `${i.recognized} erkannt` : STATUS_LABELS.NEEDS_REVIEW }}</span>
            </span>
            <span v-if="i.hints" class="chip chip-look shrink-0"><span>{{ i.hints }}<span class="sr-only">{{ i.hints === 1 ? ' Angabe' : ' Angaben' }}</span> ansehen</span></span>
            <RowChevron />
          </RouterLink>
        </li>
      </ul>
    </template>

    <template v-if="recent.length">
      <div class="flex items-baseline justify-between gap-3">
        <h2 class="section-label">Zuletzt</h2>
        <button v-if="recent.length > RECENT" type="button" class="btn-plain -mb-1 mr-2 shrink-0 !text-[0.9375rem] font-semibold" :aria-expanded="all" @click="all = !all">
          {{ all ? 'Weniger anzeigen' : 'Alle anzeigen' }}
        </button>
      </div>
      <ul class="group" aria-label="Zuletzt">
        <li v-for="i in all ? recent : recent.slice(0, RECENT)" :key="i.id">
          <button type="button" class="row w-full text-left active:bg-fill" @click="show(i.id)">
            <span class="min-w-0 flex-1">
              <span class="block truncate">{{ importTitle(i) }}</span>
              <span class="row-sub block truncate" :class="{ '!text-danger': i.status === 'FAILED' }">{{ i.status === 'DONE' ? enteredLine(i, tripTitle(i.tripId)) : STATUS_LABELS[i.status] }}</span>
            </span>
            <span v-if="i.status === 'DONE' && i.message" class="chip shrink-0">Hinweis</span>
            <span class="row-sub shrink-0">{{ day(i) }}</span>
            <RowChevron />
          </button>
        </li>
      </ul>
    </template>

    <template v-if="loaded && !imports.length">
      <h2 class="section-label">So geht’s</h2>
      <ol class="group">
        <li v-for="(step, n) in [
          'Bestätigung wählen: Flug, Bahn, Fähre, Unterkunft, Tickets oder Mietwagen.',
          'Die App liest sie aus. Das kann ein paar Minuten dauern.',
          'Du prüfst die Angaben. Erst dann stehen sie in der Reise.',
        ]" :key="n" class="row !items-start">
          <span class="grid h-6 w-6 shrink-0 place-items-center rounded-full bg-fill text-[0.875rem] font-semibold text-accent" aria-hidden="true">{{ n + 1 }}</span>
          <span class="min-w-0 flex-1">{{ step }}</span>
        </li>
      </ol>
    </template>

    <Sheet v-if="writing" title="Text einfügen" form @close="writing = false">
      <FormBody submit-label="Hochladen" :error="act.error.value" :pending="act.pending.value" :disabled="!text.trim()" @submit="sendText">
        <FormField v-slot="{ attrs }" name="text" label="Text der Bestätigung">
          <textarea v-model="text" v-bind="attrs" data-autofocus rows="8" maxlength="100000" class="field" placeholder="Mail-Text hier einfügen" />
        </FormField>
      </FormBody>
    </Sheet>

    <Sheet v-if="opened" :title="importTitle(opened)" view @close="openId = null">
      <div class="group mt-2">
        <div class="row">
          <span class="min-w-0 flex-1" :class="opened.status === 'FAILED' ? 'text-danger' : 'text-success'">{{ STATUS_LABELS[opened.status] }}</span>
          <span class="row-sub shrink-0">{{ day(opened, true) }}</span>
        </div>
        <p v-for="it in opened.items" :key="it.id" class="row">{{ it.summary }}</p>
        <p v-if="opened.message && opened.message !== STATUS_LABELS[opened.status]" class="row text-[0.9375rem]">{{ opened.message }}</p>
      </div>
      <p v-if="act.error.value" role="alert" class="error-text !mx-0">{{ act.error.value }}</p>
      <RouterLink v-if="opened.status === 'DONE' && opened.tripId" :to="`/trips/${opened.tripId}`" class="btn btn-tinted btn-block mt-4">Zu „{{ tripTitle(opened.tripId) ?? 'Reise' }}“</RouterLink>
      <button v-if="opened.status === 'FAILED' && opened.retryable" type="button" class="btn btn-primary btn-block mt-4" :disabled="act.pending.value" @click="retry(opened)">Nochmal versuchen</button>
    </Sheet>
  </section>
</template>
