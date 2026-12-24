<script setup lang="ts">
// Sparplan einer Reise: anlegen, einzahlen, Stand sehen. Am Handy im Fenster hinter der Kachel, am Computer aufklappbar.
import { reactive, ref } from 'vue';
import { api, type SavingsPlanDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { formatDate, parseAmount } from '../lib/format';
import { moneyWithDisplay } from '../lib/displayCurrency';
import DateField from './DateField.vue';
import InfoTip from './InfoTip.vue';

const props = defineProps<{ tripId: string; currency: string }>();
const plan = defineModel<SavingsPlanDto | null>({ required: true });
const money = (n: number) => moneyWithDisplay(n, props.currency);

const create = useAction();
const record = useAction();
const setup = reactive({ target: '', deadline: '' });
const deposit = ref('');
async function createPlan() {
  const target = parseAmount(setup.target);
  if (target === null) { create.error.value = 'Bitte einen gültigen Zielbetrag eingeben, z. B. 1.200,00.'; return; }
  const res = await create.run(() => api.upsertSavings(props.tripId, { targetAmount: target, deadline: setup.deadline }));
  if (res) plan.value = res;
}
async function addDeposit() {
  const amount = parseAmount(deposit.value);
  if (!plan.value) return;
  if (amount === null) { record.error.value = 'Bitte einen gültigen Betrag eingeben.'; return; }
  const planId = plan.value.id;
  const res = await record.run(() => api.recordSavings(planId, amount));
  if (res) { plan.value = res; deposit.value = ''; }
}
</script>

<template>
  <div>
    <!-- Sparplan anlegen -->
    <template v-if="!plan">
      <div class="group">
        <div class="row">
          <label for="savings-target" class="min-w-0 flex-1">Zielbetrag</label>
          <InfoTip term="savingsTarget" />
          <input id="savings-target" v-model="setup.target" aria-label="Zielbetrag" inputmode="decimal" placeholder="z. B. 1.200,00" class="num w-36 bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
        </div>
        <label class="row gap-3"><span class="flex-1">Deadline</span>
          <DateField v-model="setup.deadline" title="Deadline" />
        </label>
        <div class="p-3"><button class="btn btn-primary btn-block" :disabled="create.pending.value || !setup.target || !setup.deadline" @click="createPlan">Plan erstellen</button></div>
      </div>
      <p v-if="create.error.value" class="error-text">{{ create.error.value }}</p>
      <p v-else class="row-sub mt-2 px-4">Aus Ziel und Deadline berechnen wir deine Monatsrate.</p>
    </template>

    <!-- Sparplan-Übersicht -->
    <template v-else>
      <div class="card p-5">
        <p class="row-sub uppercase tracking-wide">Gespart</p>
        <p class="num mt-1 text-[2.5rem] font-bold leading-none tracking-tight">{{ money(plan.savedAmount) }}</p>
        <p class="row-sub mt-1 flex flex-wrap items-center gap-x-1.5">von {{ money(plan.targetAmount) }}<InfoTip term="savingsTarget" /></p>
        <div class="progress mt-4" role="progressbar" aria-label="Sparfortschritt" :aria-valuenow="Math.round(plan.progress * 100)" aria-valuemin="0" aria-valuemax="100">
          <div :style="{ width: Math.min(100, Math.round(plan.progress * 100)) + '%' }"></div>
        </div>
        <div class="mt-4 grid grid-cols-2 gap-4">
          <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.remaining) }}</p><p class="row-sub">noch offen</p></div>
          <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.monthlyRate) }}</p><p class="row-sub flex flex-wrap items-center gap-x-1.5">pro Monat<InfoTip term="savingsMonthly" /></p></div>
        </div>
        <p class="row-sub mt-4">Deadline {{ formatDate(plan.deadline, true) }}</p>
        <p v-if="plan.goalReached" class="mt-3 rounded-xl bg-success/15 px-4 py-3 text-center text-[0.9375rem] font-semibold text-success">Ziel erreicht</p>
      </div>

      <div v-if="!plan.goalReached" class="group mt-3">
        <div class="flex items-center gap-2 p-3">
          <input v-model="deposit" aria-label="Einzahlung" inputmode="decimal" placeholder="Betrag, z. B. 50,00" class="field num" @keyup.enter="addDeposit" />
          <button class="btn btn-primary shrink-0" :disabled="record.pending.value || !deposit" @click="addDeposit">Einzahlen</button>
        </div>
      </div>
      <p v-if="record.error.value" class="error-text">{{ record.error.value }}</p>
    </template>
  </div>
</template>
