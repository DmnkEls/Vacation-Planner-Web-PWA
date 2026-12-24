<script setup lang="ts">
// Packliste einer Reise: Einträge hinzufügen, abhaken, entfernen (offline-fähig, ADR-0013). OWNER und EDITOR können
// außerdem eine eigene Vorlage anhängen oder die Liste als Vorlage speichern (#50, ADR-0026).
import { deleteEpoch, deleteWithUndo, isPendingDelete } from '../lib/undoDelete';
import { vSwipe } from '../lib/swipe';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import RouteLoader from '../components/RouteLoader.vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type PackingItemDto, type PackingSuggestionsDto, type PackingTemplateDto } from '../api/client';
import { openSuggestions, packingRequest } from '../lib/packingSuggestions';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { todayIso } from '../lib/format';
import { sortTemplates } from '../lib/listOrder';
import { MAX_TEMPLATE_NAME, attachFeedback, suggestedTemplateName } from '../lib/packingTemplates';
import PackingTemplatePickerSheet from '../components/PackingTemplatePickerSheet.vue';
import TextPromptSheet from '../components/TextPromptSheet.vue';
import PackingShareSection from '../components/PackingShareSection.vue';
import RowChevron from '../components/RowChevron.vue';
import Sheet from '../components/Sheet.vue';
import { useWide } from '../lib/useWide';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const items = ref<PackingItemDto[]>([]);
// Löschen nur im Bearbeiten-Modus (wie iOS-Listen, #86) – sonst stünde in jeder Zeile ein rotes „Entfernen“
const editing = ref(false);
const text = ref('');
const loadError = ref<string | null>(null);
const act = useAction();

/** Am Handy nur ein schmaler Balken, der Stand steht in der Zeile über der Liste. */
const wide = useWide();
const done = computed(() => items.value.filter((i) => i.checked).length);
const percent = computed(() => (items.value.length ? Math.round((done.value / items.value.length) * 100) : 0));

// Zählt Änderungen – beim Start UND beim Abschluss: Kommt eine Abfrage zurück, nachdem inzwischen etwas geändert
// wurde, ist ihre Liste veraltet und würde z. B. einen eben angelegten Eintrag wieder verschwinden lassen – dann
// neu laden. Nur beim Start zu zählen reicht nicht: Eine Abfrage, die während des Speicherns losgeht, sieht den
// neuen Eintrag noch nicht, käme aber nach ihm an (gefunden im Ende-zu-Ende-Test auf main).
let changes = 0;
async function change<T>(work: () => Promise<T>): Promise<T> {
  changes++;
  try {
    return await work();
  } finally {
    changes++;
  }
}
const loaded = ref(false);
async function load(): Promise<void> {
  try {
    const seen = changes;
    const list = await api.listPacking(tripId);
    if (seen !== changes) return load();
    items.value = list.filter((i) => !isPendingDelete(`packing:${i.id}`));
    loadError.value = null;
    loaded.value = true;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);
// Nach jedem Ende eines Löschvorgangs neu laden, auch wenn die Seite inzwischen neu geöffnet wurde.
watch(deleteEpoch, () => void load());

// Packvorschläge (#115): einmal je Besuch vormerken bzw. abholen; was schon auf der Liste steht, blendet die App aus.
// Fehler bleiben still – die Packliste funktioniert ohne.
const suggestions = ref<PackingSuggestionsDto | null>(null);
let asked = false;
async function loadSuggestions() {
  const trip = detail.trip;
  if (asked || !trip || !detail.canEdit || !loaded.value) return; // erst mit Liste, damit das Modell sie kennt
  asked = true;
  try {
    const [climate, activities] = await Promise.all([
      trip.latitude != null && trip.longitude != null && trip.startDate && trip.endDate
        ? api.climate(trip.latitude, trip.longitude, trip.startDate, trip.endDate).catch(() => null)
        : Promise.resolve(null),
      api.listActivities(tripId).catch(() => []),
    ]);
    const req = packingRequest(trip, climate, activities.map((a) => a.title), items.value.map((i) => i.text));
    if (req) {
      suggestions.value = await api.packingSuggestions(req);
      pollWhileQueued(req);
    }
  } catch {
    suggestions.value = null;
  }
}
// Solange das Sprachmodell im Hintergrund arbeitet (#151): erst alle 20 s (10 Minuten), danach jede Minute (bis zu 3 Stunden), solange die Seite offen ist. Auf dem NAS dauert ein Vorschlag bis zu eine Stunde.
let pollTimer: ReturnType<typeof setTimeout> | undefined;
function pollWhileQueued(req: Parameters<typeof api.packingSuggestions>[0], left = 210) {
  clearTimeout(pollTimer);
  if (suggestions.value?.status !== 'QUEUED' || left <= 0) return;
  pollTimer = setTimeout(async () => {
    try {
      suggestions.value = await api.packingSuggestions(req);
    } catch { /* nächster Versuch */ }
    pollWhileQueued(req, left - 1);
  }, left > 180 ? 20_000 : 60_000);
}
onUnmounted(() => clearTimeout(pollTimer));
watch(() => [detail.trip?.id, detail.canEdit, loaded.value], () => void loadSuggestions(), { immediate: true });
const openOnes = computed(() => openSuggestions(suggestions.value?.suggestions ?? [], items.value.map((i) => i.text)));
const suggesting = ref(false);
const adopt = (item: string) => act.run(async () => {
  items.value.push(await change(() => api.addPacking(tripId, item)));
});

const add = () => act.run(async () => {
  const t = text.value.trim();
  if (!t) return;
  items.value.push(await change(() => api.addPacking(tripId, t)));
  text.value = '';
});
const toggle = (i: PackingItemDto) => act.run(async () => {
  i.checked = (await change(() => api.togglePacking(tripId, i.id))).checked;
});
const remove = (i: PackingItemDto) => {
  const at = items.value.findIndex((x) => x.id === i.id);
  deleteWithUndo({
    label: i.text,
    key: `packing:${i.id}`,
    hide: () => { items.value = items.value.filter((x) => x.id !== i.id); },
    restore: () => {
      if (items.value.some((x) => x.id === i.id)) return;
      const next = [...items.value];
      next.splice(Math.min(Math.max(at, 0), next.length), 0, i);
      items.value = next;
    },
    commit: () => change(() => api.removePacking(tripId, i.id)),
  });
};

// --- Vorlagen (#50) ---

const pickerOpen = ref(false);
const templates = ref<PackingTemplateDto[]>([]);
const templatesLoading = ref(false);
const templatesError = ref<string | null>(null);
const deriveOpen = ref(false);
/** Rückmeldung nach dem Anhängen oder Speichern – wird vorgelesen (aria-live). */
const feedback = ref('');

async function openPicker() {
  pickerOpen.value = true;
  templatesError.value = null;
  templatesLoading.value = true;
  try {
    templates.value = sortTemplates(await api.listPackingTemplates());
  } catch (e) {
    templatesError.value = (e as Error).message;
  } finally {
    templatesLoading.value = false;
  }
}

const pick = (templateId: string) => act.run(async () => {
  const created = await api.attachPackingTemplate(tripId, templateId);
  items.value.push(...created);
  feedback.value = attachFeedback(created);
  pickerOpen.value = false;
});

const saveAsTemplate = (name: string) => act.run(async () => {
  await api.derivePackingTemplate(tripId, name);
  feedback.value = `„${name}“ als Vorlage gespeichert.`;
  deriveOpen.value = false;
});
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <!-- Am Computer: links Fortschritt, Vorschläge und Vorlagen, rechts die Liste -->
    <div :class="items.length ? 'cols-side' : 'cols'">
      <div v-if="items.length" :class="{ 'card mt-5 p-5': wide }">
        <template v-if="wide">
          <p class="num text-[1.75rem] font-bold leading-none">{{ done }} <span class="text-muted">von {{ items.length }}</span></p>
          <p class="row-sub mt-1">eingepackt</p>
        </template>
        <div class="progress mt-3" role="progressbar" aria-label="Fortschritt beim Packen" :aria-valuenow="percent" aria-valuemin="0" aria-valuemax="100"><div :style="{ width: percent + '%' }"></div></div>
      </div>

      <div>
        <p v-if="wide || items.length" class="section-label flex items-center justify-between max-lg:!mt-3">
          <span class="num">{{ wide ? 'Packliste' : `${done} von ${items.length} eingepackt` }}</span>
          <button v-if="detail.canEdit && items.length" class="btn-plain hit-44 !min-h-0 !px-0 !py-0 !text-[0.9375rem] font-semibold normal-case tracking-normal" :aria-pressed="editing" @click="editing = !editing">
            {{ editing ? 'Fertig' : 'Bearbeiten' }}
          </button>
        </p>
        <ul class="group" :class="{ 'max-lg:mt-3': !items.length }">
          <li v-for="i in items" :key="i.id" v-swipe="detail.canEdit ? { left: () => remove(i), right: () => toggle(i) } : {}" class="flex items-center">
            <button class="row min-w-0 flex-1 text-left active:bg-fill" :disabled="!detail.canEdit" :aria-pressed="i.checked" @click="toggle(i)">
              <span class="flex h-[22px] w-[22px] shrink-0 items-center justify-center rounded-full border-[1.5px]" :class="i.checked ? 'border-accent bg-accent' : 'border-muted/50'">
                <svg v-if="i.checked" width="12" height="10" viewBox="0 0 12 10" fill="none" aria-hidden="true"><path d="M1 5l3.5 3.5L11 1.5" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
              </span>
              <span class="min-w-0 break-words" :class="i.checked ? 'text-muted line-through' : ''">{{ i.text }}</span>
            </button>
            <button v-if="detail.canEdit && editing" class="btn-plain mr-2 shrink-0 !text-danger" :aria-label="`${i.text} entfernen`" @click="remove(i)">Entfernen</button>
          </li>
          <li v-if="!items.length" class="row row-sub">{{ detail.canEdit ? 'Noch nichts auf der Liste – schreib unten den ersten Eintrag oder hänge eine Vorlage an.' : 'Noch nichts auf der Liste.' }}</li>
          <li v-if="detail.canEdit" class="flex items-center">
            <input v-model="text" aria-label="Neuer Eintrag" placeholder="Neuer Eintrag" maxlength="255" class="field field-plain" @keyup.enter="add" />
            <button class="btn-plain mr-2 shrink-0 font-semibold" :disabled="act.pending.value || !text.trim()" @click="add">Hinzufügen</button>
          </li>
        </ul>
        <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
      </div>

      <div>
        <!-- Alles rund um die Liste: je eine Zeile mit dem Stand, der Inhalt öffnet sich im Fenster -->
        <div v-if="detail.canEdit" class="group mt-3 lg:mt-5">
          <button v-if="suggestions && (suggestions.status === 'QUEUED' || openOnes.length)" type="button" class="row w-full text-left active:bg-fill" @click="suggesting = true">
            <span class="flex-1">Vorschläge</span>
            <span class="num text-[0.9375rem] text-muted">{{ openOnes.length ? `${openOnes.length} ${openOnes.length === 1 ? 'neuer' : 'neue'}` : 'in Arbeit' }}</span>
            <RowChevron />
          </button>
          <button type="button" class="row w-full text-left active:bg-fill" :disabled="act.pending.value" @click="openPicker"><span class="flex-1">Vorlage anhängen</span><RowChevron /></button>
          <button v-if="items.length" type="button" class="row w-full text-left active:bg-fill" :disabled="act.pending.value" @click="deriveOpen = true"><span class="flex-1">Als Vorlage speichern</span><RowChevron /></button>
          <PackingShareSection v-if="detail.isOwner" :trip-id="tripId" />
        </div>
        <p class="row-sub px-4" :class="{ 'mt-2': feedback }" aria-live="polite">{{ feedback }}</p>
      </div>
    </div>

    <!-- Packvorschläge (#115): nachts per Sprachmodell, Übernahme per Tipp -->
    <Sheet v-if="suggesting" title="Vorschläge" view @close="suggesting = false">
      <ul v-if="openOnes.length" class="group" aria-label="Vorschläge für die Packliste">
        <li v-for="s in openOnes" :key="s.item" class="row">
          <div class="min-w-0 flex-1">
            <p class="font-medium">{{ s.item }}</p>
            <p class="row-sub">{{ s.reason }}</p>
          </div>
          <button class="btn-plain -mr-2 shrink-0 font-semibold" :disabled="act.pending.value" :aria-label="`${s.item} übernehmen`" @click="adopt(s.item)">Übernehmen</button>
        </li>
      </ul>
      <RouteLoader v-else-if="suggestions?.status === 'QUEUED'" size="sm" class="px-1" label="Vorschläge passend zu Ziel, Klima und Aktivitäten werden gerade erstellt – das dauert ein paar Minuten." />
      <p v-else class="px-1 text-muted" role="status">Alle Vorschläge stehen auf der Liste.</p>
      <p v-if="openOnes.length" class="row-sub mt-2 px-1">Maschinell vorgeschlagen aus Ziel, Klima und Aktivitäten – bitte selbst prüfen.</p>
      <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
    </Sheet>
    <PackingTemplatePickerSheet
      v-if="pickerOpen"
      :templates="templates"
      :loading="templatesLoading"
      :pending="act.pending.value"
      :error="templatesError ?? act.error.value"
      @pick="pick"
      @manage="pickerOpen = false; router.push({ name: 'packing-templates' })"
      @close="pickerOpen = false"
    />
    <TextPromptSheet
      v-if="deriveOpen"
      title="Als Vorlage speichern"
      label="Name der Vorlage"
      confirm-label="Speichern"
      :initial="suggestedTemplateName(todayIso())"
      :max-length="MAX_TEMPLATE_NAME"
      placeholder="z. B. Camping, Handgepäck"
      :pending="act.pending.value"
      :error="act.error.value"
      @save="saveAsTemplate"
      @close="deriveOpen = false"
    />
  </div>
</template>
