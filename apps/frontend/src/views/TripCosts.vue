<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import { api, type BalanceDto, type ExpenseDto, type SettlementDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useMeStore } from '../stores/me';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, formatMoney, parseAmount } from '../lib/format';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';

const route = useRoute();
const detail = useTripDetailStore();
const meStore = useMeStore();
const tripId = String(route.params.id);

const expenses = ref<ExpenseDto[]>([]);
const balances = ref<BalanceDto[]>([]);
const settlements = ref<SettlementDto[]>([]);
const loadError = ref<string | null>(null);
const adding = ref(false);
const add = useAction();
const settle = useAction();
const del = useAction();
const toDelete = ref<ExpenseDto | null>(null);
const form = reactive({ amount: '', description: '', payerId: '', selected: [] as string[] });

const money = (n: number) => formatMoney(n, detail.trip?.currency ?? 'EUR');
const myBalance = computed(() => balances.value.find((b) => b.userId === meStore.me?.userId)?.balance ?? 0);

async function load() {
  loadError.value = null;
  try {
    [expenses.value, balances.value, settlements.value] = await Promise.all([
      api.listExpenses(tripId), api.balances(tripId), api.settlements(tripId),
    ]);
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

// „Als bezahlt markieren": Gegenbuchung – der Schuldner zahlt den Betrag für den Empfänger.
async function markPaid(s: SettlementDto) {
  const ok = await settle.run(async () => {
    await api.addExpense(tripId, {
      amount: s.amount,
      description: `Ausgleich ${detail.nameOf(s.from)} → ${detail.nameOf(s.to)}`,
      payerId: s.from,
      participants: [s.to],
    });
    return true;
  });
  if (ok) await load();
}

async function doDelete() {
  const e = toDelete.value;
  if (!e) return;
  const ok = await del.run(async () => { await api.removeExpense(tripId, e.id); return true; });
  if (ok) {
    toDelete.value = null;
    await load();
  }
}

function open() {
  form.amount = '';
  form.description = '';
  form.payerId = meStore.me?.userId ?? detail.participants[0]?.userId ?? '';
  form.selected = detail.participants.map((p) => p.userId);
  add.error.value = null;
  adding.value = true;
}
function toggle(id: string) {
  form.selected = form.selected.includes(id) ? form.selected.filter((x) => x !== id) : [...form.selected, id];
}
async function save() {
  const amount = parseAmount(form.amount);
  if (amount === null) { add.error.value = 'Bitte einen gültigen Betrag eingeben, z. B. 12,50.'; return; }
  const ok = await add.run(async () => {
    await api.addExpense(tripId, {
      amount,
      description: form.description.trim() || undefined,
      payerId: form.payerId,
      participants: form.selected,
    });
    return true;
  });
  if (ok) { adding.value = false; await load(); }
}
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <!-- Eigener Saldo -->
    <div class="card mt-5 p-5">
      <p class="row-sub uppercase tracking-wide">Dein Saldo</p>
      <p class="num mt-1 text-[2.125rem] font-bold leading-none tracking-tight" :class="myBalance > 0.004 ? 'text-success' : myBalance < -0.004 ? 'text-danger' : ''">
        {{ money(Math.abs(myBalance)) }}
      </p>
      <p class="row-sub mt-1">
        {{ myBalance > 0.004 ? 'Du bekommst noch Geld zurück' : myBalance < -0.004 ? 'Du schuldest noch Geld' : 'Alles ausgeglichen' }}
      </p>
    </div>

    <template v-if="settlements.length">
      <p class="section-label">So gleicht ihr aus</p>
      <ul class="group">
        <li v-for="(s, i) in settlements" :key="i" class="row">
          <span class="min-w-0 flex-1 truncate">{{ detail.nameOf(s.from) }} → {{ detail.nameOf(s.to) }}</span>
          <span class="num font-semibold">{{ money(s.amount) }}</span>
          <button v-if="detail.canEdit" class="btn-plain -mr-1 shrink-0 !px-1 font-semibold" :disabled="settle.pending.value" @click="markPaid(s)">Bezahlt</button>
        </li>
      </ul>
      <p v-if="settle.error.value" class="error-text">{{ settle.error.value }}</p>
    </template>

    <p class="section-label">Ausgaben</p>
    <ul class="group">
      <li v-for="e in expenses" :key="e.id">
        <component
          :is="detail.canEdit ? 'button' : 'div'"
          class="row w-full text-left"
          :class="detail.canEdit ? 'active:bg-fill' : ''"
          :aria-label="detail.canEdit ? `${e.description || 'Ausgabe'} löschen` : undefined"
          @click="detail.canEdit && (del.error.value = null, toDelete = e)"
        >
          <div class="min-w-0 flex-1">
            <p class="truncate">{{ e.description || 'Ausgabe' }}</p>
            <p class="row-sub truncate">{{ detail.nameOf(e.payerId) }} zahlte<span v-if="e.date"> · {{ formatDate(e.date) }}</span> · für {{ e.participants.length }}</p>
          </div>
          <span class="num font-medium">{{ money(e.amount) }}</span>
        </component>
      </li>
      <li v-if="!expenses.length" class="row row-sub">Noch keine Ausgaben</li>
    </ul>
    <button v-if="detail.canEdit" class="btn btn-primary btn-block mt-4" @click="open">Ausgabe hinzufügen</button>

    <Sheet v-if="adding" title="Neue Ausgabe" @close="adding = false">
      <form class="mt-2" @submit.prevent="save">
        <div class="group">
          <input v-model="form.amount" aria-label="Betrag" inputmode="decimal" placeholder="Betrag, z. B. 12,50" class="field num" />
          <input v-model="form.description" aria-label="Beschreibung" placeholder="Wofür?" class="field" />
          <label class="row"><span class="flex-1">Bezahlt von</span>
            <select v-model="form.payerId" class="bg-transparent text-[1.0625rem] text-accent outline-none">
              <option v-for="p in detail.participants" :key="p.userId" :value="p.userId">{{ detail.nameOf(p.userId) }}</option>
            </select>
          </label>
        </div>
        <p class="section-label !mx-4">Aufteilen auf</p>
        <ul class="group">
          <li v-for="p in detail.participants" :key="p.userId">
            <button type="button" class="row w-full text-left" :aria-pressed="form.selected.includes(p.userId)" @click="toggle(p.userId)">
              <span class="flex-1">{{ detail.nameOf(p.userId) }}</span>
              <svg v-if="form.selected.includes(p.userId)" width="16" height="12" viewBox="0 0 16 12" fill="none" class="text-accent" aria-hidden="true"><path d="M1.5 6.5l4 4L14.5 1.5" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
            </button>
          </li>
        </ul>
        <p v-if="add.error.value" class="error-text !mx-0">{{ add.error.value }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="add.pending.value || !form.amount || !form.selected.length">Speichern</button>
      </form>
    </Sheet>

    <ConfirmSheet
      v-if="toDelete"
      title="Ausgabe löschen?"
      :message="`„${toDelete.description || 'Ausgabe'}“ (${money(toDelete.amount)}) wird für alle entfernt. Salden und Ausgleich werden neu berechnet.`"
      confirm-label="Löschen"
      :pending="del.pending.value"
      :error="del.error.value"
      @confirm="doDelete"
      @close="toDelete = null"
    />
  </div>
</template>
