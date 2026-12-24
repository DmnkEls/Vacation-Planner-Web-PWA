<script setup lang="ts">
// Fristenliste (#22): die Zeile führt zur Quelle (Kosten, Unterkunft, Strecke), das Häkchen daneben erledigt die
// Frist. Überfällige stehen rot. Zeitangaben rechnen mit dem Bezugstag der Liste (`today`), nicht mit der Geräteuhr.
import { computed, ref } from 'vue';
import { useRouter } from 'vue-router';
import { api, type DeadlineDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { groupDeadlines, kindLabel, relativeDayLabel, sectionLink, targetTab } from '../lib/deadlines';
import { formatDate, formatMoney, formatNearDate } from '../lib/format';
import { helpTexts, type HelpKey } from '../lib/helpTexts';
import InfoTip from './InfoTip.vue';
import RowChevron from './RowChevron.vue';

const props = withDefaults(defineProps<{
  deadlines: DeadlineDto[];
  /** Bezugstag der Liste (vom Server); danach richten sich „heute“, „morgen“ und der Status. */
  today: string;
  /** Währung der Beträge (Reisewährung). */
  currency?: string;
  /** OWNER oder EDITOR: Häkchen setzen. */
  editable?: boolean;
  /** Leertext, wenn die Liste ganz leer ist. */
  emptyText?: string;
  /** Überschrift „Anstehend“ weglassen, wenn die Seite schon eine hat (Fristen über alle Reisen). */
  bare?: boolean;
}>(), { currency: 'EUR', editable: false, emptyText: 'Noch keine Fristen', bare: false });

const emit = defineEmits<{ changed: [] }>();
const router = useRouter();
const act = useAction();

const groups = computed(() => groupDeadlines(props.deadlines));

/** Abschnitte in der Reihenfolge, in der sie auffallen: Verpasstes zuerst, Erledigtes zugeklappt am Ende. */
const sections = computed(() => [
  { key: 'missed', label: 'Verpasst', tip: 'deadlineMissed' as HelpKey, items: groups.value.missed, row: 'bg-danger/10' },
  { key: 'open', label: props.bare && !groups.value.missed.length ? '' : 'Anstehend', tip: null, items: groups.value.upcoming, row: '' },
  { key: 'done', label: '', tip: null, items: groups.value.done, row: '' },
].filter((s) => s.items.length));
/** Erledigtes ist zugeklappt, außer es gibt nichts anderes zu zeigen. */
const unfolded = ref<boolean | null>(null);
const doneOpen = computed(() => unfolded.value ?? groups.value.done.length === props.deadlines.length);


/** Zweite Zeile: „13. Jan., in 20 Tagen“; ohne Betrag nennt sie auch die Art. Erledigte zeigen statt des Countdowns, wann. */
function subLine(x: DeadlineDto): string {
  // Datum und Relativangabe bleiben jeweils in einem Stück (geschützte Leerzeichen), damit am Telefon nicht „19. / Dez.“ bricht
  const nb = (s: string) => s.replace(/ /g, '\u00a0');
  const done = x.status === 'DONE';
  const day = [nb(done ? formatDate(x.dueOn, true) : formatNearDate(x.dueOn, props.today)), done ? null : nb(relativeDayLabel(x.dueOn, props.today))];
  const text = [...day, done && x.doneOn ? nb(`erledigt am ${formatDate(x.doneOn, true)}`) : null].filter(Boolean).join(', ');
  return x.amountInTripCurrency == null ? `${kindLabel(x.kind)} ${text}` : text;
}

const open = (x: DeadlineDto) => router.push(sectionLink(targetTab(x.kind), x.tripId));
const toggle = (x: DeadlineDto) => act.run(async () => {
  await api.setDeadlineDone(x.tripId, x.kind, x.referenceId, x.status !== 'DONE');
  emit('changed');
});
</script>

<template>
  <div>
    <p v-if="!deadlines.length" class="row row-sub">{{ emptyText }}</p>

    <template v-for="s in sections" :key="s.key">
      <p v-if="s.label" class="section-label flex flex-wrap items-center gap-x-1.5">{{ s.label }}<InfoTip v-if="s.tip" :term="s.tip" /></p>
      <div class="group" :class="{ 'mt-3': s.key === 'done' }">
      <button v-if="s.key === 'done'" type="button" class="row w-full text-left active:bg-fill" :aria-expanded="doneOpen" @click="unfolded = !doneOpen">
        <span class="flex-1">Erledigt</span>
        <span class="num text-[0.9375rem] text-muted">{{ s.items.length }}</span>
        <RowChevron class="transition-transform" :class="{ 'rotate-90': doneOpen }" />
      </button>
      <ul v-if="s.key !== 'done' || doneOpen" class="rows">
        <li v-for="x in s.items" :key="x.kind + x.referenceId" class="flex items-center" :class="s.row">
          <button v-if="editable" class="flex h-[44px] w-[44px] shrink-0 items-center justify-center active:bg-fill" :aria-pressed="x.status === 'DONE'" :aria-label="x.status === 'DONE' ? `${x.title} wieder öffnen` : `${x.title} erledigen`" :disabled="act.pending.value || x.doneBySource" @click="toggle(x)">
            <span class="flex h-[22px] w-[22px] items-center justify-center rounded-full border-[1.5px]" :class="x.status === 'DONE' ? 'border-accent bg-accent' : 'border-muted/50'">
              <svg v-if="x.status === 'DONE'" width="12" height="10" viewBox="0 0 12 10" fill="none" aria-hidden="true"><path d="M1 5l3.5 3.5L11 1.5" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
            </span>
          </button>
          <button class="row min-w-0 flex-1 !pl-1 text-left active:bg-fill" @click="open(x)">
            <!-- .row ist flex: Titel und Zeile darunter brauchen einen gemeinsamen Block, sonst stehen sie nebeneinander -->
            <div class="min-w-0 flex-1">
              <span class="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span class="break-words" :class="x.status === 'DONE' ? 'text-muted line-through' : 'font-medium'">{{ x.title }}</span>
              </span>
              <span class="row-sub block break-words">{{ subLine(x) }}</span>
            </div>
            <span v-if="x.amountInTripCurrency != null" class="num shrink-0" :class="{ 'text-muted': x.status === 'DONE' }">{{ formatMoney(x.amountInTripCurrency, currency) }}</span>
            <RowChevron />
          </button>
        </li>
        <li v-if="s.key === 'done'" class="row-sub px-4 py-2">{{ helpTexts.deadlineDone.text }}</li>
      </ul>
      </div>
    </template>

    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
  </div>
</template>
