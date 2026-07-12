<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type SavingsPlanDto } from '../api/client';

const route = useRoute();
const tripId = String(route.params.id);
const plan = ref<SavingsPlanDto | null>(null);
const error = ref<string | null>(null);

const setup = reactive({ targetAmount: 1200, deadline: '' });
const record = reactive({ amount: 100 });

onMounted(load);

async function load() {
  error.value = null;
  try {
    plan.value = (await api.getSavings(tripId)) ?? null;
  } catch (e) {
    error.value = (e as Error).message;
  }
}

async function createPlan() {
  plan.value = await api.upsertSavings(tripId, {
    targetAmount: Number(setup.targetAmount),
    deadline: setup.deadline,
  });
}

async function recordSavings() {
  if (!plan.value) return;
  plan.value = await api.recordSavings(plan.value.id, Number(record.amount));
}
</script>

<template>
  <section class="rounded-2xl bg-white p-4 shadow-sm">
    <h2 class="mb-3 text-lg font-semibold">Sparplan</h2>
    <p v-if="error" class="text-red-600">{{ error }}</p>

    <div v-if="!plan" class="grid grid-cols-1 gap-3 sm:grid-cols-2">
      <input v-model.number="setup.targetAmount" type="number" placeholder="Zielbetrag (EUR)" class="rounded-lg border p-3" />
      <input v-model="setup.deadline" type="date" class="rounded-lg border p-3" />
      <button class="rounded-lg bg-teal-600 py-3 text-white sm:col-span-2" @click="createPlan">Plan erstellen</button>
    </div>

    <div v-else class="space-y-3">
      <div class="flex justify-between text-sm">
        <span>Ziel: <b>{{ plan.targetAmount }} {{ plan.currency }}</b></span>
        <span>Monatsrate: <b>{{ plan.monthlyRate }}</b></span>
      </div>
      <div class="h-3 w-full overflow-hidden rounded-full bg-slate-200">
        <div class="h-full bg-teal-600" :style="{ width: Math.round(plan.progress * 100) + '%' }"></div>
      </div>
      <div class="flex justify-between text-sm">
        <span>gespart: {{ plan.savedAmount }}</span>
        <span>noch: {{ plan.remaining }}</span>
        <span>bis: {{ plan.deadline }}</span>
      </div>
      <div v-if="plan.goalReached" class="rounded-lg bg-teal-50 p-3 text-teal-800">🎉 Ziel erreicht!</div>

      <div class="flex gap-2 pt-2">
        <input v-model.number="record.amount" type="number" placeholder="Betrag" class="flex-1 rounded-lg border p-3" />
        <button class="rounded-lg bg-teal-600 px-4 py-3 text-white" @click="recordSavings">Einzahlen</button>
      </div>
    </div>
  </section>
</template>
