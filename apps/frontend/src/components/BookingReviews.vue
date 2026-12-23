<script setup lang="ts">
// Buchungen einer Reise (#114, #155): Bestätigung direkt hier hochladen (PDF, Foto oder Mailtext), den Stand des
// Lesens sehen und Gelesenes prüfen; erst danach steht es in der Reise. Die App erkennt die Art selbst – eine PDF mit Flug und Hotel
// landet in Strecken und Unterkunft, egal wo sie hochgeladen wurde. Korrigiert wird im jeweiligen Eintrag.
import RouteLoader from './RouteLoader.vue';
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { api, uploadBooking, type BookingImportDto, type BookingReviewDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { fileProblem, importTitle, recognizedLine, SOURCE_HINTS } from '../lib/bookingImports';

type Kind = 'ROUTE' | 'STAY' | 'ACTIVITY';
const props = withDefaults(defineProps<{ tripId: string; kind?: Kind; canEdit: boolean; upload?: boolean }>(), { upload: true });
const emit = defineEmits<{ imported: [] }>();

const all = ref<BookingReviewDto[]>([]);
const act = useAction();
const send = useAction();

const shown = computed(() => all.value.filter((r) => !props.kind || r.kind === props.kind));
const PAGES: Record<string, string> = { ROUTE: 'routes', STAY: 'accommodation', ACTIVITY: 'activities' };
const PAGE_NAMES: Record<string, string> = { ROUTE: 'Strecken', STAY: 'Unterkunft', ACTIVITY: 'Aktivitäten' };
const target = (kind: string) => `/trips/${props.tripId}/${PAGES[kind] ?? ''}`;

async function loadReviews() {
  try {
    all.value = await api.bookingReviews(props.tripId);
  } catch {
    all.value = [];
  }
}

// --- Hochladen und Lesen ---
const ACCEPT = 'application/pdf,image/*,text/plain,text/html,.eml,.pdf';
const showText = ref(false);
const text = ref('');
const problem = ref<string | null>(null);
/** Importe dieser Reise, die gerade gelesen werden oder gerade fertig wurden (nur in dieser Ansicht). */
const watched = ref<BookingImportDto[]>([]);
/** Fertige Importe, deren Einträge anderswo stehen – mit Link dorthin. */
const elsewhere = ref<{ id: string; kind: string; count: number }[]>([]);
let timer: ReturnType<typeof setInterval> | undefined;

const reading = computed(() => watched.value.filter((i) => i.status === 'QUEUED' || i.status === 'IN_PROGRESS'));
const failed = computed(() => watched.value.filter((i) => i.status === 'FAILED'));
const checking = computed(() => watched.value.filter((i) => i.status === 'NEEDS_REVIEW'));

async function refresh() {
  let list: BookingImportDto[];
  try {
    list = await api.bookingImports();
  } catch {
    return; // nächster Versuch beim nächsten Takt
  }
  const before = new Map(watched.value.map((i) => [i.id, i.status]));
  // Laufende Importe dieser Reise (auch von früher), dazu alles, was diese Ansicht beobachtet
  const mine = list.filter((i) => before.has(i.id) || (i.tripId === props.tripId && (i.status === 'QUEUED' || i.status === 'NEEDS_REVIEW')));
  const wasReading = (s: string | undefined) => s === 'QUEUED' || s === 'IN_PROGRESS';
  const finished = mine.filter((i) => wasReading(before.get(i.id)) && i.status === 'DONE');
  watched.value = mine.filter((i) => i.status !== 'DONE');
  if (finished.length) {
    for (const i of finished) {
      const counts = new Map<string, number>();
      for (const item of i.items) if (item.kind !== props.kind) counts.set(item.kind, (counts.get(item.kind) ?? 0) + 1);
      for (const [kind, count] of counts) if (props.kind && PAGES[kind]) elsewhere.value.push({ id: `${i.id}:${kind}`, kind, count });
    }
    await loadReviews();
    emit('imported');
  }
  syncTimer();
}

function syncTimer() {
  if (reading.value.length && !timer) timer = setInterval(() => void refresh(), 8_000);
  if (!reading.value.length && timer) {
    clearInterval(timer);
    timer = undefined;
  }
}

async function upload(input: { file?: File; text?: string }) {
  problem.value = null;
  const created = await send.run(() => uploadBooking({
    file: input.file, fileName: input.file?.name, text: input.text, tripId: props.tripId,
  }));
  if (!created) return;
  watched.value = [...watched.value.filter((i) => i.id !== created.id), { ...created, status: 'QUEUED' }];
  text.value = '';
  showText.value = false;
  syncTimer();
}

function pick(e: Event) {
  const input = e.target as HTMLInputElement;
  const f = input.files?.[0];
  input.value = ''; // dieselbe Datei später noch einmal wählbar
  if (!f) return;
  problem.value = fileProblem(f);
  if (!problem.value) void upload({ file: f });
}

function sendText() {
  if (!text.value.trim()) {
    problem.value = 'Füge den Text der Bestätigung ein.';
    return;
  }
  void upload({ text: text.value.trim() });
}

const dismiss = (id: string) => { watched.value = watched.value.filter((i) => i.id !== id); };

onMounted(async () => {
  await Promise.all([loadReviews(), props.canEdit && props.upload ? refresh() : Promise.resolve()]);
});
onUnmounted(() => clearInterval(timer));

const confirm = (r: BookingReviewDto) => act.run(async () => {
  await api.confirmBookingReview(props.tripId, r.kind, r.itemId);
  all.value = all.value.filter((x) => x.itemId !== r.itemId);
});
</script>

<template>
  <div v-if="shown.length || (canEdit && upload)" class="mb-4">
    <template v-if="shown.length">
      <p class="section-label mb-2">{{ shown.length === 1 ? '1 Eintrag zu prüfen' : `${shown.length} Einträge zu prüfen` }}</p>
      <ul class="group" aria-label="Importierte Einträge zu prüfen">
        <li v-for="r in shown" :key="r.itemId" class="row">
          <div class="min-w-0 flex-1">
            <RouterLink v-if="!kind" :to="target(r.kind)" class="font-medium text-accent">{{ r.summary }}</RouterLink>
            <p v-else class="font-medium">{{ r.summary }}</p>
            <p class="row-sub">Importiert. {{ SOURCE_HINTS[r.source] }}</p>
          </div>
          <button v-if="canEdit" type="button" class="btn-plain shrink-0 font-semibold" :disabled="act.pending.value"
                  :aria-label="`${r.summary} bestätigen`" @click="confirm(r)">Bestätigen</button>
        </li>
      </ul>
      <p v-if="act.error.value" class="error-text mt-2">{{ act.error.value }}</p>
    </template>

    <template v-if="canEdit && upload">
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
        <label class="btn btn-plain cursor-pointer whitespace-nowrap text-center text-accent" :class="{ 'pointer-events-none opacity-60': send.pending.value }">
          {{ send.pending.value ? 'Wird hochgeladen …' : 'Buchung hochladen' }}
          <input type="file" class="sr-only" :accept="ACCEPT" :disabled="send.pending.value" @change="pick" />
        </label>
        <button type="button" class="btn btn-plain whitespace-nowrap text-accent" :aria-expanded="showText" aria-label="Mail-Text einfügen" @click="showText = !showText">Mail-Text</button>
      </div>
      <div v-if="showText" class="mt-2 grid gap-2">
        <textarea v-model="text" rows="5" maxlength="100000" class="field w-full" aria-label="Text der Bestätigung" placeholder="Mail-Text der Bestätigung hier einfügen" />
        <button type="button" class="btn btn-primary" :disabled="send.pending.value" @click="sendText">Text auswerten</button>
      </div>
      <p v-if="problem || send.error.value" class="error-text mt-2">{{ problem || send.error.value }}</p>
      <p v-else-if="!reading.length" class="row-sub mt-2 px-1">
        PDF, Foto oder Mail-Text – Flug, Bahn, Unterkunft, Tickets und Mietwagen werden erkannt.
      </p>
    </template>
  </div>
</template>
