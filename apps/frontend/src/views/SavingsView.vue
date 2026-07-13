<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type SavingsPlanDto } from '../api/client';

const route = useRoute();
const router = useRouter();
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
const eur = (n: number) => n.toLocaleString('de-DE', { style: 'currency', currency: 'EUR' });
</script>

<template>
  <section>
    <button class="text-[12px] text-muted transition-colors hover:text-ink" @click="router.push({ name: 'trips' })">
      ← Zurück zu Trips
    </button>
    <h1 class="mt-2 text-[22px] font-semibold tracking-tight">Sparplan</h1>
    <p v-if="error" class="mt-2 text-[13px] text-rose-600">{{ error }}</p>

    <!-- Plan anlegen -->
    <div v-if="!plan" class="mt-5 rounded-card border border-line bg-surface p-4">
      <p class="text-[13px] text-muted">Lege Zielbetrag und Deadline fest – wir berechnen die Monatsrate.</p>
      <div class="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
        <input v-model.number="setup.targetAmount" type="number" placeholder="Zielbetrag (EUR)" class="num rounded-[10px] border border-line bg-canvas px-3 py-2.5 text-[14px] outline-none focus:border-accent" />
        <input v-model="setup.deadline" type="date" class="num rounded-[10px] border border-line bg-canvas px-3 py-2.5 text-[14px] outline-none focus:border-accent" />
      </div>
      <button class="mt-3 rounded-[10px] bg-accent px-4 py-2.5 text-[13px] font-medium text-white transition-colors hover:bg-accent-strong" @click="createPlan">Plan erstellen</button>
    </div>

    <!-- Plan-Übersicht -->
    <div v-else class="mt-5 rounded-card border border-line bg-surface p-5">
      <div class="flex items-baseline justify-between">
        <span class="text-[12px] uppercase tracking-[0.12em] text-muted">Ziel</span>
        <span class="num text-[20px] font-semibold">{{ eur(plan.targetAmount) }}</span>
      </div>

      <div class="mt-4 h-2 w-full overflow-hidden rounded-full bg-canvas">
        <div class="h-full rounded-full bg-accent transition-[width] duration-300" :style="{ width: Math.min(100, Math.round(plan.progress * 100)) + '%' }"></div>
      </div>

      <div class="mt-3 grid grid-cols-3 gap-2 text-center">
        <div>
          <p class="num text-[15px] font-medium">{{ eur(plan.savedAmount) }}</p>
          <p class="text-[11px] text-muted">gespart</p>
        </div>
        <div>
          <p class="num text-[15px] font-medium">{{ eur(plan.remaining) }}</p>
          <p class="text-[11px] text-muted">noch offen</p>
        </div>
        <div>
          <p class="num text-[15px] font-medium">{{ eur(plan.monthlyRate) }}</p>
          <p class="text-[11px] text-muted">pro Monat</p>
        </div>
      </div>

      <p class="mt-3 text-center text-[12px] text-muted">
        Deadline {{ new Date(plan.deadline).toLocaleDateString('de-DE') }}
      </p>

      <div v-if="plan.goalReached" class="mt-4 rounded-[10px] bg-accent/10 px-4 py-3 text-center text-[13px] font-medium text-accent">
        Ziel erreicht – schön!
      </div>

      <div class="mt-5 flex items-center gap-2 border-t border-line pt-4">
        <input v-model.number="record.amount" type="number" placeholder="Betrag" class="num w-full rounded-[10px] border border-line bg-canvas px-3 py-2.5 text-[14px] outline-none focus:border-accent" />
        <button class="shrink-0 rounded-[10px] bg-ink px-4 py-2.5 text-[13px] font-medium text-white transition-colors hover:bg-black" @click="recordSavings">Einzahlen</button>
      </div>
    </div>
  </section>
</template>
