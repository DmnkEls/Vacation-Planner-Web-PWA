<script setup lang="ts">
// Geplante Kosten im Detail: Betrag, Raten mit „Bezahlt“ und wer wie viel trägt. Ändern geht über „Bearbeiten“.
import { computed } from 'vue';
import type { CostItemDto, PaymentDto } from '../api/client';
import { CATEGORY_LABELS, inTripCurrency } from '../lib/budget';
import { fromCents, itemShares, splitLabel } from '../lib/costSplit';
import { dueLabel, paidPercent } from '../lib/costView';
import { moneyWithDisplay } from '../lib/displayCurrency';
import { formatMoney, formatNearDate, todayIso } from '../lib/format';
import { useTripDetailStore } from '../stores/tripDetail';
import Sheet from './Sheet.vue';

const props = defineProps<{ item: CostItemDto; currency: string; canEdit: boolean; paying: boolean; error: string | null }>();
const emit = defineEmits<{ close: []; edit: []; pay: [paymentId: string] }>();

const detail = useTripDetailStore();
const today = todayIso();
const money = (n: number) => moneyWithDisplay(n, props.currency);
const foreign = computed(() => props.item.currency !== props.currency);

const payments = computed(() => props.item.payments.map((p, i) => ({
  ...p,
  name: props.item.payments.length > 1 ? `Rate ${i + 1}` : 'Zahlung',
  amountText: money(inTripCurrency(p.amount, props.item.exchangeRate)) + (foreign.value ? ` (${formatMoney(p.amount, props.item.currency)})` : ''),
  ...status(p),
})));
function status(p: PaymentDto): { text: string; late: boolean } {
  if (!p.paidOn) return dueLabel(p.date, today);
  return { text: `bezahlt am ${formatNearDate(p.paidOn, today)}${p.paidBy ? ` von ${detail.dativeOf(p.paidBy)}` : ''}`, late: false };
}
const hasOpenPayment = computed(() => props.item.payments.some((p) => !p.paidOn));

const participantIds = computed(() => detail.participants.map((p) => p.userId));
const shares = computed(() => [...itemShares(props.item, participantIds.value)].map(([userId, cents]) => ({ userId, amount: fromCents(cents) })));
</script>

<template>
  <Sheet :title="item.title" view @close="emit('close')">
    <div class="card p-4">
      <p class="text-[0.9375rem] text-muted">{{ CATEGORY_LABELS[item.category] }}, {{ item.actual === null ? 'geschätzt' : 'gebucht' }}<template v-if="item.bookedBy"> von {{ detail.dativeOf(item.bookedBy) }}</template></p>
      <p class="num mt-1 text-[1.75rem] font-bold leading-tight tracking-tight">{{ money(item.totalInTripCurrency) }}</p>
      <p v-if="foreign" class="row-sub num">{{ formatMoney(item.actual ?? item.estimate ?? 0, item.currency) }} zum Kurs {{ item.exchangeRate.toLocaleString('de-DE', { maximumFractionDigits: 6 }) }}</p>
      <div class="progress mt-3" aria-hidden="true"><div :style="{ width: `${paidPercent({ paid: item.paidInTripCurrency, open: item.openInTripCurrency })}%` }"></div></div>
      <p class="num mt-2.5 flex flex-wrap justify-between gap-x-4 text-[0.9375rem]">
        <span>{{ money(item.paidInTripCurrency) }} bezahlt</span>
        <span class="font-semibold">{{ money(item.openInTripCurrency) }} offen</span>
      </p>
    </div>

    <h3 class="section-label">Zahlungen</h3>
    <ul class="group">
      <li v-for="p in payments" :key="p.id" class="row">
        <div class="min-w-0 flex-1">
          <p class="num break-words">{{ p.amountText }}</p>
          <p class="row-sub" :class="{ '!text-danger': p.late }">{{ p.name }}, {{ p.text }}</p>
        </div>
        <button v-if="canEdit && !p.paidOn" type="button" class="btn-plain -mr-2 shrink-0 font-semibold" :disabled="paying" @click="emit('pay', p.id)">
          Bezahlt<span class="sr-only">: {{ p.name }}, {{ p.amountText }}</span>
        </button>
      </li>
      <li v-if="!payments.length" class="row row-sub">Noch keine Zahlung geplant.</li>
    </ul>
    <p v-if="error" role="alert" class="error-text">{{ error }}</p>
    <p v-if="canEdit && hasOpenPayment" class="row-sub px-4 pt-2">„Bezahlt“ trägt das heutige Datum und dich ein. Beides lässt sich unter „Bearbeiten“ ändern.</p>

    <template v-if="shares.length > 1">
      <h3 class="section-label">Verteilung, {{ splitLabel(item, participantIds) }}</h3>
      <dl class="group">
        <div v-for="s in shares" :key="s.userId" class="row justify-between">
          <dt class="min-w-0 truncate">{{ detail.nameOf(s.userId) }}</dt>
          <dd class="num shrink-0">{{ money(s.amount) }}</dd>
        </div>
      </dl>
    </template>

    <button v-if="canEdit" type="button" class="btn btn-tinted btn-block mt-5" @click="emit('edit')">Bearbeiten</button>
  </Sheet>
</template>
