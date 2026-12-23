<script setup lang="ts">
// Reiter „Ausgaben“: was unterwegs schon bezahlt wurde. Antippen zeigt die Aufteilung, Wischen nach links löscht.
import type { ExpenseDto } from '../api/client';
import { moneyWithDisplay } from '../lib/displayCurrency';
import { formatDate } from '../lib/format';
import { vSwipe } from '../lib/swipe';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import RowChevron from './RowChevron.vue';

const props = defineProps<{ expenses: ExpenseDto[]; currency: string; canEdit: boolean }>();
const emit = defineEmits<{ open: [expenseId: string]; remove: [expense: ExpenseDto]; add: [] }>();

const detail = useTripDetailStore();
const meStore = useMeStore();
const money = (n: number) => moneyWithDisplay(n, props.currency);
const payer = (e: ExpenseDto) => (e.payerId === meStore.me?.userId ? 'Du hast' : `${detail.nameOf(e.payerId)} hat`);
</script>

<template>
  <ul v-if="expenses.length" class="group mt-4 lg:max-w-2xl">
    <li v-for="e in expenses" :key="e.id" v-swipe="canEdit ? { left: () => emit('remove', e) } : {}">
      <button type="button" class="row w-full text-left active:bg-fill" @click="emit('open', e.id)">
        <span class="min-w-0 flex-1">
          <span class="line-clamp-2 break-words">{{ e.description || 'Ausgabe' }}</span>
          <span class="row-sub block break-words">{{ payer(e) }} bezahlt<template v-if="e.date">, {{ formatDate(e.date) }}</template></span>
        </span>
        <span class="num max-w-[55%] shrink-0 text-right">{{ money(e.amount) }}</span>
        <RowChevron />
      </button>
    </li>
  </ul>
  <div v-else class="card mt-4 p-4 lg:max-w-2xl">
    <p class="font-semibold">Noch keine Ausgaben</p>
    <p class="mt-1 text-[0.9375rem] text-muted">Hier steht, was ihr unterwegs bezahlt, zum Beispiel Essen, Taxi oder Eintritt. Daraus rechnet die App aus, wer wem etwas schuldet.</p>
    <button v-if="canEdit" type="button" class="btn btn-primary btn-block mt-4" @click="emit('add')">Ausgabe hinzufügen</button>
  </div>
</template>
