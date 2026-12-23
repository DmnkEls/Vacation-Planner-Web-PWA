<script setup lang="ts">
// Reiter „Geplant“: Summe mit Balken, offene und bezahlte Kosten, darunter der eigene Stand.
import { computed, ref } from 'vue';
import type { BudgetDto, CostItemDto, TransferDto } from '../api/client';
import { CATEGORY_LABELS } from '../lib/budget';
import { nextDueLine, paidPercent, settleWith, splitByOpen, standClass, standLabel } from '../lib/costView';
import { moneyWithDisplay } from '../lib/displayCurrency';
import { todayIso } from '../lib/format';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';
import InfoTip from './InfoTip.vue';
import RowChevron from './RowChevron.vue';

const props = defineProps<{ budget: BudgetDto; currency: string; balance: number; transfers: TransferDto[]; canEdit: boolean }>();
const emit = defineEmits<{ open: [itemId: string]; add: []; settle: [] }>();

const detail = useTripDetailStore();
const meStore = useMeStore();
const today = todayIso();
const money = (n: number) => moneyWithDisplay(n, props.currency);

const details = ref(false);
const total = computed(() => props.budget.total);
const estimated = computed(() => total.value.total - total.value.booked);
const items = computed(() => splitByOpen(props.budget));
const due = (item: CostItemDto) => nextDueLine(item, today, money);
const partner = computed(() => settleWith(props.transfers, meStore.me?.userId, detail.nameOf));
</script>

<template>
  <!-- Am Computer: links Summe und eigener Stand, rechts die Kosten -->
  <div :class="{ 'cols-side': budget.items.length }">
    <div v-if="!budget.items.length" class="card mt-4 p-4 lg:max-w-2xl">
      <p class="font-semibold">Noch nichts geplant</p>
      <p class="mt-1 text-[0.9375rem] text-muted">Hier steht, was die Reise kosten wird, zum Beispiel Flug, Hotel oder Mietwagen. Raten erscheinen auch unter Fristen.</p>
      <button v-if="canEdit" type="button" class="btn btn-primary btn-block mt-4" @click="emit('add')">Geplante Kosten hinzufügen</button>
    </div>

    <template v-else>
      <div class="card mt-4">
        <button type="button" class="block w-full p-4 text-left active:bg-fill" :aria-expanded="details" aria-controls="cost-details" @click="details = !details">
          <span class="flex items-center justify-between gap-3 text-[0.9375rem] text-muted">Reise insgesamt<RowChevron class="transition-transform" :class="details ? '-rotate-90' : 'rotate-90'" /></span>
          <span class="num mt-1 block text-[2.125rem] font-bold leading-tight tracking-tight">{{ money(total.total) }}</span>
          <span class="progress mt-3 block" aria-hidden="true"><span class="block" :style="{ width: `${paidPercent(total)}%` }"></span></span>
          <span class="num mt-2.5 flex flex-wrap justify-between gap-x-4 text-[0.9375rem]">
            <span>{{ money(total.paid) }} bezahlt</span>
            <span class="font-semibold">{{ money(total.open) }} offen</span>
          </span>
        </button>
        <div v-show="details" id="cost-details" class="border-t border-line">
          <dl class="divide-y divide-line">
            <div v-for="c in budget.categories" :key="c.category" class="row justify-between">
              <dt class="min-w-0 break-words">{{ CATEGORY_LABELS[c.category] }}</dt>
              <dd class="num max-w-[60%] shrink-0 text-right">{{ money(c.total) }}</dd>
            </div>
          </dl>
          <div class="border-t border-line px-4 py-3 text-[0.9375rem] text-muted">
            <template v-if="estimated > 0">
              <p v-if="total.booked > 0" class="num">Davon gebucht {{ money(total.booked) }}</p>
              <div class="num flex flex-wrap items-center gap-x-1.5">Davon geschätzt {{ money(estimated) }}<InfoTip term="costsSplit" /></div>
            </template>
            <p v-else>Alles davon ist gebucht.</p>
          </div>
        </div>
      </div>

      <div>
        <template v-if="items.open.length">
          <h2 class="section-label">Offen</h2>
          <ul class="group">
            <li v-for="item in items.open" :key="item.id">
              <button type="button" class="row w-full text-left active:bg-fill" @click="emit('open', item.id)">
                <span class="min-w-0 flex-1">
                  <span class="line-clamp-2 break-words">{{ item.title }}</span>
                  <span class="row-sub num block" :class="{ '!text-danger': due(item).late }">{{ due(item).text }}</span>
                </span>
                <span class="num max-w-[55%] shrink-0 text-right">
                  <span class="block">{{ money(item.openInTripCurrency) }}<span class="sr-only"> offen</span></span>
                  <span v-if="item.paidInTripCurrency > 0" class="row-sub block">von {{ money(item.totalInTripCurrency) }}</span>
                </span>
                <RowChevron />
              </button>
            </li>
          </ul>
        </template>

        <template v-if="items.paid.length">
          <h2 class="section-label">Bezahlt</h2>
          <ul class="group">
            <li v-for="item in items.paid" :key="item.id">
              <button type="button" class="row w-full text-left active:bg-fill" @click="emit('open', item.id)">
                <span class="min-w-0 flex-1">
                  <span class="line-clamp-2 break-words">{{ item.title }}</span>
                  <span class="row-sub block">{{ CATEGORY_LABELS[item.category] }}</span>
                </span>
                <span class="num max-w-[55%] shrink-0 text-right">{{ money(item.totalInTripCurrency) }}<span class="sr-only"> bezahlt</span></span>
                <RowChevron />
              </button>
            </li>
          </ul>
        </template>
      </div>
    </template>

    <div v-if="partner">
      <h2 class="section-label">Dein Stand</h2>
      <button type="button" class="card row w-full text-left active:bg-fill" @click="emit('settle')">
        <span class="min-w-0 flex-1">
          <span class="block">{{ standLabel(balance) }}</span>
          <span class="row-sub block break-words">{{ partner }}</span>
        </span>
        <span class="num max-w-[55%] shrink-0 text-right font-semibold" :class="standClass(balance)">{{ money(Math.abs(balance)) }}</span>
        <RowChevron />
      </button>
    </div>
  </div>
</template>
