<script setup lang="ts">
// Fristenliste (#22): die Zeile führt zur Quelle (Kosten, Unterkunft, Strecke), das Häkchen daneben erledigt die
// Frist. Überfällige stehen rot. Zeitangaben rechnen mit dem Bezugstag der Liste (`today`), nicht mit der Geräteuhr.
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { api, type DeadlineDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { groupDeadlines, kindLabel, relativeDayLabel, statusLabel, targetTab } from '../lib/deadlines';
import { formatDate, formatMoney } from '../lib/format';
import type { HelpKey } from '../lib/helpTexts';
import InfoTip from './InfoTip.vue';

const props = withDefaults(defineProps<{
  deadlines: DeadlineDto[];
  /** Bezugstag der Liste (vom Server); danach richten sich „heute“, „morgen“ und der Status. */
  today: string;
  /** Währung der Beträge (Reisewährung). */
  currency?: string;
  /** OWNER oder EDITOR: Häkchen setzen. */
  editable?: boolean;
  /** Optional: Reisetitel für die Übersicht über alle Reisen. */
  titleOf?: (tripId: string) => string | undefined;
  /** Leertext, wenn die Liste ganz leer ist. */
  emptyText?: string;
}>(), { currency: 'EUR', editable: false, titleOf: undefined, emptyText: 'Noch keine Fristen' });

const emit = defineEmits<{ changed: [] }>();
const router = useRouter();
const act = useAction();

const groups = computed(() => groupDeadlines(props.deadlines));

/** Abschnitte in der Reihenfolge, in der sie auffallen: Verpasstes zuerst, Erledigtes zuletzt. */
const sections = computed(() => [
  { key: 'missed', label: 'Verpasst', tip: 'deadlineMissed' as HelpKey, items: groups.value.missed, row: 'bg-danger/10', chip: 'chip-danger' },
  { key: 'open', label: 'Anstehend', tip: null, items: groups.value.upcoming, row: '', chip: '' },
  { key: 'done', label: 'Erledigt', tip: 'deadlineDone' as HelpKey, items: groups.value.done, row: '', chip: 'chip-booked' },
].filter((s) => s.items.length));

const dateLabel = (iso: string) => formatDate(iso, iso.slice(0, 4) !== props.today.slice(0, 4));

/** Zweite Zeile: Art · Datum (relativ) · Betrag · Reise · erledigt am. */
function subLine(x: DeadlineDto): string {
  // Erledigte zeigen keinen Countdown mehr – nur den Tag und, wenn gesetzt, das Erledigt-Datum
  // Datum und Relativangabe bleiben jeweils in einem Stück (geschützte Leerzeichen), damit am Telefon nicht „19. / Dez.“ bricht
  const nb = (s: string) => s.replace(/ /g, '\u00a0');
  const day = x.status === 'DONE' ? formatDate(x.dueOn, true) : `${nb(dateLabel(x.dueOn))} (${nb(relativeDayLabel(x.dueOn, props.today))})`;
  const parts = [kindLabel(x.kind), day];
  if (x.amountInTripCurrency != null) parts.push(formatMoney(x.amountInTripCurrency, props.currency));
  const title = props.titleOf?.(x.tripId);
  if (title) parts.push(title);
  if (x.status === 'DONE' && x.doneOn) parts.push(nb(`erledigt am ${formatDate(x.doneOn, true)}`));
  // Umbruch nur vor dem Trennpunkt (Leerzeichen davor, geschütztes dahinter): keine Zeile endet mit „·“,
  // die Fortsetzung beginnt erkennbar mit „· …“
  return parts.join(' ·\u00a0');
}

const open = (x: DeadlineDto) => router.push({ name: targetTab(x.kind), params: { id: x.tripId } });
const toggle = (x: DeadlineDto) => act.run(async () => {
  await api.setDeadlineDone(x.tripId, x.kind, x.referenceId, x.status !== 'DONE');
  emit('changed');
});
</script>

<template>
  <div>
    <p v-if="!deadlines.length" class="row row-sub">{{ emptyText }}</p>

    <template v-for="s in sections" :key="s.key">
      <p class="section-label mt-5 flex items-center gap-x-1.5">{{ s.label }}<InfoTip v-if="s.tip" :term="s.tip" /></p>
      <ul class="group">
        <li v-for="x in s.items" :key="x.kind + x.referenceId" class="flex items-center" :class="s.row">
          <button v-if="editable" class="flex h-[44px] w-[44px] shrink-0 items-center justify-center active:bg-fill" :aria-pressed="x.status === 'DONE'" :aria-label="x.status === 'DONE' ? `${x.title} wieder öffnen` : `${x.title} erledigen`" :disabled="act.pending.value || x.doneBySource" @click="toggle(x)">
            <span class="flex h-[22px] w-[22px] items-center justify-center rounded-full border-[1.5px]" :class="x.status === 'DONE' ? 'border-accent bg-accent' : 'border-muted/50'">
              <svg v-if="x.status === 'DONE'" width="12" height="10" viewBox="0 0 12 10" fill="none" aria-hidden="true"><path d="M1 5l3.5 3.5L11 1.5" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
            </span>
          </button>
          <button class="row min-w-0 flex-1 text-left active:bg-fill" @click="open(x)">
            <!-- .row ist flex: Titel und Zeile darunter brauchen einen gemeinsamen Block, sonst stehen sie nebeneinander -->
            <div class="min-w-0 flex-1">
              <span class="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span class="break-words" :class="x.status === 'DONE' ? 'text-muted line-through' : 'font-medium'">{{ x.title }}</span>
                <span class="chip" :class="s.chip">{{ statusLabel(x.status) }}</span>
              </span>
              <span class="row-sub block break-words">{{ subLine(x) }}</span>
            </div>
            <span class="shrink-0 self-center text-muted" aria-hidden="true">›</span>
          </button>
        </li>
      </ul>
    </template>

    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
  </div>
</template>
