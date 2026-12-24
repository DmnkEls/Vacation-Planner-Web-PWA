<script setup lang="ts">
// Reiter „Ausgleich“: der eigene Stand, die nötigen Überweisungen und wer was trägt (#27).
import type { CostSplitDto, TransferDto } from '../api/client';
import { differenceLabel } from '../lib/costSplit';
import { standClass, standLabel } from '../lib/costView';
import { moneyWithDisplay } from '../lib/displayCurrency';
import { formatDate } from '../lib/format';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import InfoTip from './InfoTip.vue';

const props = defineProps<{
  split: CostSplitDto | null; transfers: TransferDto[]; balance: number; currency: string; canEdit: boolean; pending: boolean; error: string | null;
}>();
const emit = defineEmits<{ paid: [transfer: TransferDto] }>();

const detail = useTripDetailStore();
const meStore = useMeStore();
const money = (n: number) => moneyWithDisplay(n, props.currency);
</script>

<template>
  <div class="cols">
    <div>
      <div class="card mt-3 p-4 lg:mt-4">
        <p class="text-[0.9375rem] text-muted">{{ standLabel(balance) }}</p>
        <p class="num mt-1 text-[2.125rem] font-bold leading-tight tracking-tight" :class="standClass(balance)">{{ money(Math.abs(balance)) }}</p>
      </div>

      <template v-if="transfers.length">
        <h2 class="section-label lg:mb-3 flex flex-wrap items-center gap-x-1.5">So gleicht ihr aus<InfoTip term="costsSettlement" /></h2>
        <ul class="group">
          <li v-for="t in transfers" :key="`${t.from}-${t.to}`" class="row">
            <div class="min-w-0 flex-1">
              <!-- Der Pfeil bleibt beim ersten Namen, umgebrochen wird nur dahinter -->
              <p class="break-words">{{ detail.nameOf(t.from) }}&nbsp;→ {{ detail.nameOf(t.to) }}</p>
              <p class="num font-semibold">{{ money(t.amount) }}</p>
            </div>
            <button v-if="canEdit" type="button" class="btn-plain -mr-2 shrink-0 font-semibold" :disabled="pending" @click="emit('paid', t)">
              Bezahlt<span class="sr-only">: {{ detail.nameOf(t.from) }} an {{ detail.nameOf(t.to) }}</span>
            </button>
          </li>
        </ul>
        <p v-if="error" role="alert" class="error-text">{{ error }}</p>
      </template>
    </div>

    <!-- Wer trägt was (#27): die Differenzen ergeben zusammen null -->
    <div v-if="split && split.persons.length">
      <h2 class="section-label lg:mb-3 flex flex-wrap items-center gap-x-1.5">Wer trägt was<InfoTip term="costsSplitPersons" /></h2>
      <ul class="group">
        <!-- Oben Name und die eine Zahl, auf die es ankommt; darunter die Herleitung über die volle Breite (#87) -->
        <li v-for="p in split.persons" :key="p.userId" class="row !block">
          <div class="flex flex-wrap items-baseline justify-between gap-x-3">
            <p class="max-w-full truncate">{{ detail.nameOf(p.userId) }}</p>
            <p>
              <span class="num font-semibold" :class="standClass(p.difference)">{{ money(Math.abs(p.difference)) }}</span>
              <span class="row-sub ml-1">{{ differenceLabel(p.difference, p.userId === meStore.me?.userId) }}</span>
            </p>
          </div>
          <p class="row-sub">
            <span class="whitespace-nowrap">Anteil {{ money(p.share) }}</span> ·
            <span class="whitespace-nowrap">gezahlt {{ money(p.paid) }}</span> ·
            <span class="whitespace-nowrap">offen {{ money(p.open) }}</span>
          </p>
          <!-- Der Sparvorschlag gehört zur Person: was sie noch aufbringen muss, verteilt bis zum Reisebeginn -->
          <p v-if="p.savingsRate !== null && p.savingsTarget > 0.004" class="row-sub">
            <span class="whitespace-nowrap">spart {{ money(p.savingsRate) }} im Monat</span>
            <template v-if="p.savingsDeadline">{{ ' ' }}<span class="whitespace-nowrap">bis {{ formatDate(p.savingsDeadline, true) }}</span></template>
          </p>
        </li>
      </ul>
    </div>
  </div>
</template>
