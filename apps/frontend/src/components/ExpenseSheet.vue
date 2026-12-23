<script setup lang="ts">
// Eine Ausgabe im Detail: wer bezahlt hat und wie viel auf wen entfällt.
import { computed } from 'vue';
import type { ExpenseDto } from '../api/client';
import { allocate, cents, fromCents } from '../lib/costSplit';
import { moneyWithDisplay } from '../lib/displayCurrency';
import { formatDate } from '../lib/format';
import { useTripDetailStore } from '../stores/tripDetail';
import Sheet from './Sheet.vue';

const props = defineProps<{ expense: ExpenseDto; currency: string; canEdit: boolean }>();
const emit = defineEmits<{ close: []; remove: [] }>();

const detail = useTripDetailStore();
const money = (n: number) => moneyWithDisplay(n, props.currency);
/** Gleichmäßig auf die Beteiligten, wie in der Kostenverteilung. */
const shares = computed(() => {
  const ids = props.expense.participants.length ? props.expense.participants : [props.expense.payerId];
  const parts = allocate(cents(props.expense.amount), ids.map(() => 1));
  return ids.map((userId, i) => ({ userId, amount: fromCents(parts[i]) }));
});
</script>

<template>
  <Sheet :title="expense.description || 'Ausgabe'" view @close="emit('close')">
    <div class="card p-4">
      <p class="num text-[1.75rem] font-bold leading-tight tracking-tight">{{ money(expense.amount) }}</p>
      <p class="mt-1 text-[0.9375rem] text-muted">Bezahlt von {{ detail.dativeOf(expense.payerId) }}<template v-if="expense.date"> am {{ formatDate(expense.date, true) }}</template></p>
    </div>
    <h3 class="section-label">Aufgeteilt auf</h3>
    <dl class="group">
      <div v-for="s in shares" :key="s.userId" class="row justify-between">
        <dt class="min-w-0 truncate">{{ detail.nameOf(s.userId) }}</dt>
        <dd class="num shrink-0">{{ money(s.amount) }}</dd>
      </div>
    </dl>
    <button v-if="canEdit" type="button" class="btn btn-danger btn-block mt-5" @click="emit('remove')">Ausgabe löschen</button>
  </Sheet>
</template>
