<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
// Buchung prüfen: Beleg und erkannte Angaben nebeneinander (am Handy untereinander), ein Schritt je Buchung, am Ende
// die Zusammenfassung. Erst „In die Reise eintragen“ legt etwas an.
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type BookingDraftViewDto, type TripDto } from '../api/client';
import {
  addable, changedCount, emptyEntry, KIND_NAMES, markText, MODES, patternOf, ROWS, rowHints, rowText, SHARED_ROWS, summaryOf, toDraft,
  toEntries, toShared, type Entry, type EntryKind, type Row,
} from '../lib/bookingDraft';
import { importTitle, SOURCE_HINTS } from '../lib/bookingImports';
import { useAction } from '../lib/useAction';

const importId = useRoute().params.importId as string;
const router = useRouter();
const view = ref<BookingDraftViewDto | null>(null);
const trips = ref<TripDto[]>([]);
const tripId = ref('');
const entries = ref<Entry[]>([]);
const shared = ref<Record<string, string>>({});
const readShared = ref<Record<string, string>>({});
/** 0 … Zahl der Einträge − 1: Prüfen, danach die Zusammenfassung. */
const step = ref(0);
/** Beschriftung der gewählten Zeile; ihre Stelle im Beleg ist hervorgehoben und sie lässt sich ändern. */
const active = ref<string | null>(null);
const adding = ref(false);
const discarding = ref(false);
const heading = ref<HTMLElement | null>(null);
const receipt = ref<HTMLElement | null>(null);
const load = useAction();
const act = useAction();

const entry = computed<Entry | undefined>(() => entries.value[step.value]);
const editable = computed(() => trips.value.filter((t) => t.status !== 'ARCHIVED'));
const airports = computed(() => view.value?.airports ?? {});
const general = computed(() => (view.value?.hints ?? []).filter((h) => !h.field).map((h) => h.message));

onMounted(() => load.run(async () => {
  const [draft, list] = await Promise.all([api.bookingDraft(importId), api.listTrips()]);
  trips.value = list;
  entries.value = toEntries(draft.draft);
  shared.value = toShared(draft.draft);
  readShared.value = { ...shared.value };
  if (editable.value.some((t) => t.id === draft.tripId)) tripId.value = draft.tripId ?? '';
  view.value = draft;
}));

/** „Flug 2 von 3“ – gezählt innerhalb der Art. */
function nameOf(e: Entry, of = false): string {
  const same = entries.value.filter((x) => x.kind === e.kind);
  const name = KIND_NAMES[e.kind][0];
  return same.length === 1 ? name : `${name} ${same.indexOf(e) + 1}${of ? ` von ${same.length}` : ''}`;
}

const isShared = (row: Row) => SHARED_ROWS.includes(row);
const valuesOf = (e: Entry, row: Row) => (isShared(row) ? shared.value : e.values);
const rowsOf = (e: Entry) => [...ROWS[e.kind], ...SHARED_ROWS];
const sharedChanged = (key: string) => shared.value[key] !== readShared.value[key];
const hintsOf = (e: Entry, row: Row) => (isShared(row)
  ? rowHints(row, '', view.value?.hints ?? [], sharedChanged)
  : rowHints(row, e.path, view.value?.hints ?? [], (key) => e.values[key] !== e.read[key]));
const isOpen = (e: Entry, row: Row) => active.value === row.label || (e.path === null && !isShared(row));
const openHints = (e: Entry) => ROWS[e.kind].filter((r) => hintsOf(e, r).length).length;
const sharedHints = computed(() => SHARED_ROWS.filter((r) => entry.value === undefined && entries.value[0] && hintsOf(entries.value[0], r).length).length);
const sharedChanges = computed(() => SHARED_ROWS.filter((r) => r.fields.some((x) => sharedChanged(x.key))).length);
const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

const patterns = (e: Entry, rows: Row[]) => rows.flatMap((r) => r.fields.map((x) => {
  const value = valuesOf(e, r)[x.key] ?? '';
  return patternOf(x.type, value, view.value?.text ?? '', airports.value[value.toUpperCase()]);
})).filter((x): x is RegExp => x !== null);
const pieces = computed(() => {
  const e = entry.value;
  if (!view.value || !e) return [];
  return markText(view.value.text ?? '', patterns(e, ROWS[e.kind]), patterns(e, rowsOf(e).filter((r) => r.label === active.value)), patterns(e, SHARED_ROWS));
});
const notFound = computed(() => active.value !== null && !pieces.value.some((p) => p.mark === 'active'));

// Nur der Beleg rollt zur Stelle, nicht die Seite
watch([active, step, view], async () => {
  await nextTick();
  const box = receipt.value;
  // Ohne gewählte Angabe zu diesem Flug oder Hotel, nicht zur Buchungsnummer ganz oben
  const mark = ['[data-mark=active]', '[data-mark=known]', ''].map((which) => box?.querySelector<HTMLElement>(`mark${which}`)).find(Boolean);
  if (box && mark) box.scrollTop = Math.max(0, mark.offsetTop - box.clientHeight / 3);
});

/** Der Knopf der Zeile verschwindet beim Öffnen; der Fokus geht auf die Felder an seiner Stelle über. */
async function open(row: Row, e: MouseEvent) {
  const line = (e.currentTarget as HTMLElement).parentElement;
  active.value = row.label;
  await nextTick();
  line?.querySelector<HTMLElement>('[tabindex="-1"]')?.focus({ preventScroll: true });
}

async function goTo(n: number) {
  step.value = Math.min(Math.max(n, 0), entries.value.length);
  active.value = null;
  adding.value = false;
  discarding.value = false;
  await nextTick();
  heading.value?.focus();
}
const next = computed(() => {
  const e = entries.value[step.value + 1];
  return e ? `Weiter zu ${nameOf(e)}` : 'Weiter zur Zusammenfassung';
});
const add = (kind: EntryKind) => {
  entries.value.push(emptyEntry(kind));
  void goTo(entries.value.length - 1);
};
const remove = (e: Entry) => {
  entries.value = entries.value.filter((x) => x !== e);
  void goTo(step.value);
};

const enter = () => act.run(async () => {
  if (!tripId.value) throw new Error('Bitte eine Reise wählen.');
  const done = await api.enterBookingImport(importId, tripId.value, toDraft(entries.value, shared.value));
  // Mit Hinweis (z. B. „war schon eingetragen“) zurück zur Liste, dort öffnet er sich; sonst gleich in die Reise
  await router.push(done?.status === 'DONE' && !done.message ? `/trips/${tripId.value}` : { path: '/import', query: { eintrag: importId } });
});
const discard = () => act.run(async () => {
  await api.discardBookingImport(importId);
  await router.push('/import');
});
</script>

<template>
  <section>
    <div class="page-head">
      <BackLink to="/import" label="Buchung importieren" />
      <h1 class="large-title">Buchung prüfen</h1>
    </div>
    <p v-if="load.pending.value" class="row-sub mt-1 px-1" role="status">Wird geladen …</p>
    <template v-if="load.error.value">
      <p class="error-text mt-4" role="alert">{{ load.error.value }}</p>
      <RouterLink to="/import" class="btn btn-tinted mt-3 w-full">Zu den Importen</RouterLink>
    </template>

    <template v-if="view">
      <p class="row-sub mt-1 px-1">{{ importTitle(view) }}. In der Reise steht davon noch nichts.</p>
      <ul v-if="general.length || view.source === 'SCAN'" class="review-note mt-3" aria-label="Hinweise zum Beleg">
        <li v-if="view.source === 'SCAN'">{{ SOURCE_HINTS.SCAN }}</li>
        <li v-for="g in general" :key="g">{{ g }}</li>
      </ul>

      <div v-if="entry" class="mt-4 gap-x-5 lg:grid lg:grid-cols-2 lg:items-start">
        <div class="receipt-box min-w-0">
          <p class="section-label !mt-0">Beleg</p>
          <div ref="receipt" class="receipt" tabindex="0" role="region" aria-label="Text des Belegs">
            <template v-for="(p, n) in pieces" :key="n"><mark v-if="p.mark !== 'none'" :data-mark="p.mark">{{ p.text }}</mark><template v-else>{{ p.text }}</template></template>
          </div>
          <p class="row-sub mt-2 px-4" aria-live="polite">
            {{ active === null ? 'Tippe eine Angabe an: Die Stelle im Beleg wird markiert, und du kannst sie ändern.'
              : notFound ? `„${active}“ finde ich so nicht im Beleg.` : `„${active}“ ist im Beleg markiert.` }}
          </p>
        </div>

        <div class="min-w-0">
          <h2 ref="heading" tabindex="-1" class="section-label outline-none lg:!mt-0">{{ nameOf(entry, true) }}</h2>
          <div class="group">
            <div v-for="row in rowsOf(entry)" :key="row.label" :class="{ 'review-look': hintsOf(entry, row).length }">
              <button v-if="!isOpen(entry, row)" type="button" class="row review-row w-full text-left" @click="open(row, $event)">
                <span class="text-muted">{{ row.label }}</span>
                <span class="min-w-0 break-words font-medium">{{ rowText(row, valuesOf(entry, row), airports) || 'fehlt' }}</span>
                <span v-for="h in hintsOf(entry, row)" :key="h" class="review-hint">{{ h }}</span>
              </button>
              <div v-else class="px-4 py-2.5 outline-none" tabindex="-1">
                <div class="grid gap-2" :class="{ 'grid-cols-2': row.fields.length > 1 }">
                  <label v-for="x in row.fields" :key="x.key" class="row-sub min-w-0">
                    {{ x.label }}
                    <select v-if="x.type === 'mode'" v-model="valuesOf(entry, row)[x.key]" class="field review-input">
                      <option v-for="(name, key) in MODES" :key="key" :value="key">{{ name }}</option>
                    </select>
                    <input
                      v-else v-model="valuesOf(entry, row)[x.key]" class="field review-input"
                      :type="x.type === 'date' || x.type === 'time' ? x.type : 'text'" :maxlength="x.type === 'code' ? 3 : 200"
                      :placeholder="x.type === 'code' ? 'z. B. DUS' : undefined" autocomplete="off" @focus="active = row.label"
                    />
                  </label>
                </div>
                <p v-for="h in hintsOf(entry, row)" :key="h" class="review-hint mt-1">{{ h }}</p>
              </div>
            </div>
          </div>
          <button type="button" class="btn btn-tinted mt-4 w-full" @click="goTo(step + 1)">{{ next }}</button>
          <div class="mt-1 flex justify-between">
            <button v-if="step > 0" type="button" class="btn-plain" @click="goTo(step - 1)">Zurück</button>
            <button type="button" class="btn-plain ml-auto" @click="remove(entry)">{{ nameOf(entry) }} weglassen</button>
          </div>
        </div>
      </div>

      <div v-else class="mx-auto mt-4 max-w-xl">
        <h2 ref="heading" tabindex="-1" class="section-label !mt-0 outline-none">Zusammenfassung</h2>
        <ul class="group">
          <li v-for="(e, n) in entries" :key="n">
            <button type="button" class="row w-full text-left" :aria-label="`${nameOf(e)} ansehen: ${summaryOf(e).title}`" @click="goTo(n)">
              <span class="min-w-0 flex-1">
                <span class="block break-words font-medium">{{ summaryOf(e).title }}</span>
                <span class="row-sub block">{{ summaryOf(e).line }}</span>
                <span v-if="e.path === null" class="row-sub block">Von dir ergänzt</span>
                <span v-else-if="changedCount(e)" class="row-sub block">{{ plural(changedCount(e), 'Angabe', 'Angaben') }} von dir korrigiert</span>
                <span v-if="openHints(e)" class="review-hint block">{{ plural(openHints(e), 'Angabe', 'Angaben') }} noch ansehen</span>
              </span>
              <span class="shrink-0 text-accent" aria-hidden="true">Ändern</span>
            </button>
          </li>
          <li v-if="!entries.length" class="row text-muted">Keine Buchung übrig</li>
        </ul>
        <div v-if="entries.length" class="group mt-3">
          <div v-for="row in SHARED_ROWS" :key="row.label" class="row review-row" :class="{ 'review-look': hintsOf(entries[0], row).length }">
            <span class="text-muted">{{ row.label }}</span>
            <span class="min-w-0 break-words font-medium">{{ rowText(row, shared) || 'fehlt' }}</span>
            <span v-for="h in hintsOf(entries[0], row)" :key="h" class="review-hint">{{ h }}</span>
          </div>
        </div>
        <p v-if="sharedChanges || sharedHints" class="row-sub mt-2 px-4">Buchungs-Nr. und Preis änderst du in jedem Eintrag, sie gelten für alle.</p>

        <p class="section-label">Eintragen in</p>
        <div class="group">
          <label class="row">
            <span class="flex-1">Reise</span>
            <select v-model="tripId" class="max-w-[65%] bg-transparent text-right text-accent outline-none">
              <option value="" disabled>Reise wählen</option>
              <option v-for="t in editable" :key="t.id" :value="t.id">{{ t.title }}</option>
            </select>
          </label>
        </div>

        <p v-if="act.error.value" class="error-text mt-3" role="alert">{{ act.error.value }}</p>
        <button type="button" class="btn btn-primary mt-4 w-full" :disabled="act.pending.value || !entries.length" @click="enter">In die Reise eintragen</button>
        <button type="button" class="btn btn-tinted mt-2 w-full" :aria-expanded="adding" @click="adding = !adding">Buchung fehlt? Ergänzen</button>
        <div v-if="adding" class="mt-2 flex flex-wrap gap-2" role="group" aria-label="Was fehlt?">
          <button v-for="k in addable(entries)" :key="k" type="button" class="btn btn-tinted" @click="add(k)">{{ KIND_NAMES[k][0] }}</button>
        </div>
        <button v-if="!discarding" type="button" class="btn btn-plain mt-1 w-full" @click="discarding = true">Nicht übernehmen</button>
        <div v-else class="mt-3">
          <p class="row-sub px-1">Der gelesene Beleg wird gelöscht, in der Reise ändert sich nichts.</p>
          <div class="mt-2 grid grid-cols-2 gap-2">
            <button type="button" class="btn btn-tinted" @click="discarding = false">Behalten</button>
            <button type="button" class="btn btn-danger" :disabled="act.pending.value" @click="discard">Löschen</button>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
/* Bleibt beim Ändern im Blick, auch wenn die Angabe weiter unten steht */
.receipt-box {
  position: sticky;
  top: calc(3.5rem + var(--safe-top, 0px));
  z-index: 5;
  padding-bottom: 8px;
  background: var(--c-canvas);
}
.receipt {
  position: relative; /* offsetTop der Markierungen zählt ab hier */
  max-height: 9.5rem;
  overflow: auto;
  padding: 14px 16px;
  border-radius: var(--radius-card);
  background: var(--c-surface);
  font: 0.875rem/1.5 ui-monospace, Consolas, monospace;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.receipt mark {
  padding: 0 2px;
  border-radius: 3px;
  color: inherit;
  background: color-mix(in srgb, var(--c-accent) 18%, transparent);
}
.receipt mark[data-mark='active'] {
  background: var(--c-look-mark);
  outline: 2px solid var(--c-look-line);
}
.review-row {
  display: grid;
  grid-template-columns: 6.5rem minmax(0, 1fr);
  gap: 2px 10px;
  align-items: baseline;
  font-size: 0.9375rem;
}
.review-row .review-hint {
  grid-column: 2;
}
.review-hint {
  font-size: 0.8125rem;
  color: var(--c-look-text);
}
.review-look,
.review-note {
  background: var(--c-look);
}
.review-note {
  padding: 10px 16px;
  border-radius: var(--radius-card);
  font-size: 0.9375rem;
  color: var(--c-look-text);
}
.review-input {
  margin-top: 4px;
}
@media (min-width: 64rem) {
  .receipt-box {
    top: 1rem;
  }
  .receipt {
    max-height: calc(100vh - 8.5rem);
  }
}
</style>
