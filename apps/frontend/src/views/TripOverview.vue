<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type SavingsPlanDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, formatMoney, parseAmount } from '../lib/format';
import WeatherCard from '../components/WeatherCard.vue';

const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const plan = ref<SavingsPlanDto | null>(null);
const loadError = ref<string | null>(null);
const create = useAction();
const record = useAction();
const setup = reactive({ target: '', deadline: '' });
const deposit = ref('');

const currency = computed(() => detail.trip?.currency ?? 'EUR');
const money = (n: number) => formatMoney(n, currency.value);
const terms = computed(() => detail.trip?.paymentTerms ?? {});
const hasTerms = computed(() => !!(terms.value.depositAmount || terms.value.balanceAmount));

async function load() {
  try {
    plan.value = (await api.getSavings(tripId)) ?? null;
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

async function createPlan() {
  const target = parseAmount(setup.target);
  if (target === null) { create.error.value = 'Bitte einen gültigen Zielbetrag eingeben, z. B. 1.200,00.'; return; }
  const res = await create.run(() => api.upsertSavings(tripId, { targetAmount: target, deadline: setup.deadline }));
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
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <WeatherCard
      v-if="detail.trip && detail.trip.latitude != null && detail.trip.longitude != null"
      :trip-id="tripId" :lat="detail.trip.latitude" :lon="detail.trip.longitude"
      :start="detail.trip.startDate" :end="detail.trip.endDate"
    />

    <!-- Sparplan anlegen -->
    <template v-if="!plan && !loadError">
      <p class="section-label">Sparplan</p>
      <div class="group">
        <label class="row"><span class="flex-1">Zielbetrag</span>
          <input v-model="setup.target" aria-label="Zielbetrag" inputmode="decimal" placeholder="z. B. 1.200,00" class="num w-36 bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
        </label>
        <label class="row"><span class="flex-1">Deadline</span>
          <input v-model="setup.deadline" type="date" class="num bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
        </label>
        <div class="p-3"><button class="btn btn-primary btn-block" :disabled="create.pending.value || !setup.target || !setup.deadline" @click="createPlan">Plan erstellen</button></div>
      </div>
      <p v-if="create.error.value" class="error-text">{{ create.error.value }}</p>
      <p v-else class="row-sub mt-2 px-4">Aus Ziel und Deadline berechnen wir deine Monatsrate.</p>
    </template>

    <!-- Sparplan-Übersicht -->
    <template v-else-if="plan">
      <p class="section-label">Dein Sparplan</p>
      <div class="card p-5">
        <p class="row-sub uppercase tracking-wide">Gespart</p>
        <p class="num mt-1 text-[2.5rem] font-bold leading-none tracking-tight">{{ money(plan.savedAmount) }}</p>
        <p class="row-sub mt-1">von {{ money(plan.targetAmount) }}</p>
        <div class="progress mt-4" role="progressbar" aria-label="Sparfortschritt" :aria-valuenow="Math.round(plan.progress * 100)" aria-valuemin="0" aria-valuemax="100">
          <div :style="{ width: Math.min(100, Math.round(plan.progress * 100)) + '%' }"></div>
        </div>
        <div class="mt-4 grid grid-cols-2 gap-4">
          <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.remaining) }}</p><p class="row-sub">noch offen</p></div>
          <div><p class="num text-[1.25rem] font-semibold">{{ money(plan.monthlyRate) }}</p><p class="row-sub">pro Monat</p></div>
        </div>
        <p class="row-sub mt-4">Deadline {{ formatDate(plan.deadline, true) }}</p>
        <p v-if="plan.goalReached" class="mt-3 rounded-xl bg-success/15 px-4 py-3 text-center text-[0.9375rem] font-semibold text-success">Ziel erreicht</p>
      </div>

      <div v-if="!plan.goalReached" class="group mt-3">
        <div class="flex items-center gap-2 p-3">
          <input v-model="deposit" aria-label="Einzahlung" inputmode="decimal" placeholder="Betrag, z. B. 50,00" class="field num rounded-xl bg-fill" @keyup.enter="addDeposit" />
          <button class="btn btn-primary shrink-0" :disabled="record.pending.value || !deposit" @click="addDeposit">Einzahlen</button>
        </div>
      </div>
      <p v-if="record.error.value" class="error-text">{{ record.error.value }}</p>
    </template>

    <!-- Zahlungsplan -->
    <template v-if="hasTerms">
      <p class="section-label">Zahlungen an den Veranstalter</p>
      <div class="group">
        <div v-if="terms.depositAmount" class="row">
          <div class="flex-1"><p>Anzahlung</p><p v-if="terms.depositDueDate" class="row-sub">fällig {{ formatDate(terms.depositDueDate, true) }}</p></div>
          <span class="num font-medium">{{ money(terms.depositAmount) }}</span>
        </div>
        <div v-if="terms.balanceAmount" class="row">
          <div class="flex-1"><p>Restzahlung</p><p v-if="terms.balanceDueDate" class="row-sub">fällig {{ formatDate(terms.balanceDueDate, true) }}</p></div>
          <span class="num font-medium">{{ money(terms.balanceAmount) }}</span>
        </div>
      </div>
    </template>
  </div>
</template>
