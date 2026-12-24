<script setup lang="ts">
// Fristen als Liste (#22): links der Tag, daneben worum es geht, rechts was zu tun ist. Die Zeile führt zur Quelle
// (Kosten, Unterkunft, Strecke). „Bezahlt“ trägt die Zahlung bei den Kosten ein, „Erledigt“ gibt es nur für Stornofristen
// auf der Seite der Reise; Flüge und Check-ins gehen von selbst vorbei. Rot sind nur überfällige Zahlungen. Zeitangaben
// rechnen mit `today` vom Server.
import { computed, nextTick, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { api, type DeadlineDto } from '../api/client';
import { useMeStore } from '../stores/me';
import { useAction } from '../lib/useAction';
import { useWide } from '../lib/useWide';
import { dateParts, deadlineNote, deadlineTitle, isOverdue, isPayment, sectionLink, targetTab } from '../lib/deadlines';
import { formatDate, formatMoney } from '../lib/format';
import { payWithUndo } from '../lib/payments';
import { offerUndo } from '../lib/undoDelete';
import RowChevron from './RowChevron.vue';

export interface DeadlineRow {
  deadline: DeadlineDto;
  /** Währung des Betrags (Reisewährung). */
  currency: string;
  /** OWNER oder EDITOR: „Bezahlt“ und „Erledigt“. */
  editable: boolean;
  /** Name der Reise, wenn die Liste mehrere Reisen mischt. */
  tripTitle?: string;
}
const props = defineProps<{ rows: DeadlineRow[]; /** Bezugstag der Liste. */ today: string }>();
/** Neu laden. Nach „Bezahlt“ und „Erledigt“ meldet sich stattdessen `deleteEpoch`, auch nach „Rückgängig“. */
const emit = defineEmits<{ changed: [] }>();

const me = useMeStore();
const wide = useWide();
const act = useAction();

/** Der Rest steht hinter „N weitere anzeigen“; ein einzelner Rest wäre so lang wie der Knopf und steht gleich da. */
const limit = computed(() => (wide.value ? 10 : 8));
const all = ref(false);
const hidden = computed(() => (all.value || props.rows.length <= limit.value + 1 ? 0 : props.rows.length - limit.value));
const list = ref<HTMLElement | null>(null);
async function showAll() {
  const at = limit.value;
  all.value = true;
  await nextTick();
  list.value?.querySelectorAll('a')[at]?.focus({ preventScroll: true });
}

const items = computed(() => props.rows.slice(0, props.rows.length - hidden.value).map((row, i, shown) => {
  const d = row.deadline;
  const done = d.status === 'DONE';
  return {
    ...row, d, done,
    late: isOverdue(d),
    date: dateParts(d.dueOn, props.today),
    sameDay: i > 0 && shown[i - 1].deadline.dueOn === d.dueOn,
    title: deadlineTitle(d, row.tripTitle),
    note: deadlineNote(d, props.today, row.tripTitle),
    amount: isPayment(d) && d.amountInTripCurrency != null ? formatMoney(d.amountInTripCurrency, row.currency) : null,
    action: actionOf(row),
  };
}));

/** Was die Taste rechts tut; ohne Taste führt nur die Zeile weiter. Bezahltes ändert man bei den Kosten, Stornofristen in der Reise. */
function actionOf({ deadline: d, editable, tripTitle }: DeadlineRow): 'Bezahlt' | 'Erledigt' | 'Wieder öffnen' | null {
  if (!editable) return null;
  if (d.status === 'DONE') return d.doneBySource ? null : 'Wieder öffnen';
  if (isPayment(d)) return 'Bezahlt';
  return d.kind === 'ACCOMMODATION_CANCELLATION' && !tripTitle ? 'Erledigt' : null;
}
const perform = (d: DeadlineDto, action: ReturnType<typeof actionOf>) => act.run(async () => {
  const mark = (done: boolean) => api.setDeadlineDone(d.tripId, d.kind, d.referenceId, done);
  if (action === 'Bezahlt') {
    if (!await payWithUndo(d.tripId, d.referenceId, me.me?.userId ?? '')) emit('changed'); // inzwischen bezahlt oder gelöscht
  } else if (action === 'Erledigt') {
    await mark(true);
    offerUndo(`Stornofrist ${d.title} erledigt`, () => mark(false));
  } else {
    await mark(false);
    emit('changed');
  }
});
</script>

<template>
  <div>
    <div class="group">
      <ul ref="list" class="rows">
        <li v-for="x in items" :key="x.d.tripId + x.d.kind + x.d.referenceId" class="flex items-center" :class="{ 'bg-danger/10': x.late }">
          <RouterLink :to="sectionLink(targetTab(x.d.kind), x.d.tripId)" class="row min-w-0 flex-1 !pl-2 active:bg-fill">
            <span class="num w-11 shrink-0 text-center leading-tight" :class="x.late ? 'text-danger' : { 'text-muted': x.done }">
              <span v-if="x.sameDay" class="sr-only">{{ formatDate(x.d.dueOn) }}</span>
              <template v-else>
                <span class="block font-semibold">{{ x.date.day }}</span>{{ ' ' }}
                <span class="block text-[0.8125rem]" :class="{ 'text-muted': !x.late }">{{ x.date.month }}<span v-if="x.date.year" class="block">{{ ' ' }}{{ x.date.year }}</span></span>
              </template>
            </span>{{ ' ' }}
            <span class="min-w-0 flex-1">
              <span class="flex flex-wrap items-baseline gap-x-2" :class="{ 'text-muted': x.done }">
                <span class="min-w-0 [overflow-wrap:anywhere]">{{ x.title }}</span>{{ ' ' }}
                <span v-if="x.amount" class="num whitespace-nowrap text-[0.9375rem]">{{ x.amount }}</span>
              </span>{{ ' ' }}
              <span class="row-sub block break-words" :class="{ '!text-danger': x.late }">{{ x.note }}</span>
            </span>
            <RowChevron v-if="!x.action" />
          </RouterLink>
          <button
            v-if="x.action" type="button" class="btn-plain mr-2 shrink-0 font-semibold" :disabled="act.pending.value" @click="perform(x.d, x.action)"
          >{{ x.action }}<span class="sr-only">: {{ x.title }}{{ x.amount ? `, ${x.amount}` : '' }}</span></button>
        </li>
      </ul>
      <button v-if="hidden" type="button" class="row w-full !pl-16 text-left font-semibold text-accent active:bg-fill" @click="showAll">{{ hidden }} weitere anzeigen</button>
    </div>
    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>
  </div>
</template>
