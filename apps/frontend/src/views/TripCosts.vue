<script setup lang="ts">
import { sortExpenses } from '../lib/listOrder';
import DateField from '../components/DateField.vue';
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, type BalanceDto, type BudgetDto, type CostItemDto, type CostSplitDto, type ExpenseDto, type SettlementDto, type TransferDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useMeStore } from '../stores/me';
import { useAction } from '../lib/useAction';
import { useFormErrors } from '../lib/useFormErrors';
import { useOpenNew } from '../lib/useOpenNew';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { parseAmount, todayIso } from '../lib/format';
import type { FieldError } from '../lib/formErrors';
import { CATEGORY_LABELS, COST_CATEGORIES, MAX_COST_ITEMS, MAX_PAYMENTS, costItemErrors, emptyForm, formOf, toInput, type CostItemForm } from '../lib/budget';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { splitPreview } from '../lib/costSplit';
import { COST_TABS, costTab, type CostTab } from '../lib/costView';
import { activeTrip } from '../lib/nowTrip';
import { payWithUndo } from '../lib/payments';
import RateSuggestion from '../components/RateSuggestion.vue';
import Sheet from '../components/Sheet.vue';
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import MoreFields from '../components/MoreFields.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import CostItemSheet from '../components/CostItemSheet.vue';
import CostsExpenses from '../components/CostsExpenses.vue';
import CostsPlanned from '../components/CostsPlanned.vue';
import CostsSettlement from '../components/CostsSettlement.vue';
import ExpenseSheet from '../components/ExpenseSheet.vue';
import PlusIcon from '../components/PlusIcon.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import { deleteEpoch, deleteWithUndo, isPendingDelete, offerUndo } from '../lib/undoDelete';
import InfoTip from '../components/InfoTip.vue';
import { displayCurrency, ensureRate, moneyWithDisplay } from '../lib/displayCurrency';

const route = useRoute();
const router = useRouter();
const detail = useTripDetailStore();
const meStore = useMeStore();
const tripId = String(route.params.id);

// Der Reiter steht in der Adresse: Neuladen und Links aus den Fristen landen richtig, „Zurück“ führt zur Reise.
const running = !!detail.trip && activeTrip([detail.trip], todayIso()) !== null;
const show = (ansicht: CostTab) => router.replace({ query: { ...route.query, ansicht } });
const tab = computed<CostTab>({ get: () => costTab(route.query.ansicht, running), set: (to) => void show(to) });

const expenses = ref<ExpenseDto[]>([]);
const balances = ref<BalanceDto[]>([]);
const settlements = ref<SettlementDto[]>([]);
// Wer trägt was (#27): Soll, gezahlt, offen und Differenz je Person über geplante Kosten und Ausgaben
const split = ref<CostSplitDto | null>(null);
const loadError = ref<string | null>(null);
const adding = ref(false);
const add = useAction();
const settle = useAction();
const hiddenExpenses = ref<Set<string>>(new Set());
const visibleExpenses = computed(() => sortExpenses(expenses.value.filter((e) => !hiddenExpenses.value.has(e.id) && !isPendingDelete(`expense:${e.id}`))));
const form = reactive({ amount: '', description: '', payerId: '', selected: [] as string[] });
const expenseErrors = useFormErrors('expense', () => {
  const missing: FieldError[] = [];
  if (!form.amount.trim()) missing.push({ field: 'amount', message: 'Trag ein, wie viel es war.', missing: true });
  if (!form.selected.length) missing.push({ field: 'participants', message: 'Wähl mindestens eine Person.', missing: true });
  if (missing.length || parseAmount(form.amount) !== null) return missing;
  return [{ field: 'amount', message: 'Bitte einen gültigen Betrag eingeben, z. B. 12,50.' }];
});

// Geplante Kosten je Buchung (#26): Budget in Reiserwährung, Positionen mit Zahlungen.
const budget = ref<BudgetDto | null>(null);
const costSheet = ref(false);
/** Im Detail geöffnete geplante Kosten; nach dem Bearbeiten stehen dort die neuen Werte. */
const openedItemId = ref<string | null>(null);
const openedItem = computed(() => budget.value?.items.find((i) => i.id === openedItemId.value) ?? null);
const openedExpenseId = ref<string | null>(null);
const openedExpense = computed(() => visibleExpenses.value.find((e) => e.id === openedExpenseId.value) ?? null);
const editing = ref<CostItemDto | null>(null);
const costForm = reactive<CostItemForm>(emptyForm('EUR', todayIso()));
const saveCost = useAction();
const pay = useAction();
const removeCost = useAction();
const toRemoveCost = ref<CostItemDto | null>(null);
const tripCurrency = computed(() => detail.trip?.currency ?? 'EUR');
const currencyOptions = computed(() => [tripCurrency.value, ...COMMON_CURRENCIES.filter((c) => c !== tripCurrency.value)]);
const foreignCurrency = computed(() => costForm.currency !== tripCurrency.value);
// In Reiserwährung ist das Kursfeld weg – ein alter Kurs darin würde das Speichern verhindern
watch(foreignCurrency, (foreign) => { if (!foreign) costForm.exchangeRate = ''; });
const costErrors = useFormErrors('cost', () => costItemErrors(costForm, tripCurrency.value));
/** Beim Bearbeiten sind die weiteren Angaben offen, wenn schon etwas ausgefüllt ist. */
const hasCostExtras = computed(() => costForm.currency !== tripCurrency.value || !!costForm.exchangeRate.trim()
  || !!costForm.bookedBy || costForm.payments.length > 0 || costForm.splitMode === 'SHARES');

// Anzeigewährung (#110): Beträge in Reisewährung, bei fremder Währung mit Gegenwert („≈ …“)
const money = (n: number) => moneyWithDisplay(n, detail.trip?.currency ?? 'EUR');
watch([() => detail.trip?.currency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });
// Die Ausgleichsliste deckt beide Quellen ab; ohne sie (älterer Server) gelten die Ausgleichsvorschläge der Ausgaben
const transfers = computed(() => split.value?.transfers ?? settlements.value);
const myPerson = computed(() => split.value?.persons.find((p) => p.userId === meStore.me?.userId));
const myBalance = computed(() => myPerson.value?.difference ?? balances.value.find((b) => b.userId === meStore.me?.userId)?.balance ?? 0);
const participantIds = computed(() => detail.participants.map((p) => p.userId));
/** Vorschau im Formular (#27): was von der Position auf jeden Teilnehmer entfällt. */
const preview = computed(() => splitPreview(costForm, participantIds.value));
const previewOf = (userId: string) => { const amount = preview.value.get(userId); return amount === undefined ? '–' : money(amount); };

async function load() {
  loadError.value = null;
  try {
    [expenses.value, balances.value, settlements.value, budget.value, split.value] = await Promise.all([
      api.listExpenses(tripId), api.balances(tripId), api.settlements(tripId), api.getBudget(tripId), api.getCostSplit(tripId),
    ]);
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);
// Nach jedem Ende eines Löschvorgangs und nach „Bezahlt“ neu laden, auch wenn die Seite inzwischen neu geöffnet wurde.
watch(deleteEpoch, () => void load());

// „Bezahlt“ beim Ausgleich: Gegenbuchung – der Schuldner zahlt den Betrag für den Empfänger.
async function settleTransfer(t: TransferDto) {
  const names = `${detail.nameOf(t.from)} → ${detail.nameOf(t.to)}`;
  const added = await settle.run(() =>
    api.addExpense(tripId, { amount: t.amount, description: `Ausgleich ${names}`, payerId: t.from, participants: [t.to] }));
  if (added) offerUndo(`Ausgleich ${names} eingetragen`, () => api.removeExpense(tripId, added.id));
}

function openCost(item: CostItemDto | null) {
  editing.value = item;
  Object.assign(costForm, item ? formOf(item) : emptyForm(tripCurrency.value, todayIso()));
  costErrors.reset();
  saveCost.error.value = null;
  costSheet.value = true;
}

async function saveCostItem() {
  if (!(await costErrors.validate())) return;
  const { input } = toInput(costForm, tripCurrency.value);
  if (!input) return;
  const ok = await saveCost.run(async () => {
    if (editing.value) await api.replaceCostItem(tripId, editing.value.id, input);
    else await api.addCostItem(tripId, input);
    return true;
  });
  if (ok) { costSheet.value = false; await load(); }
}

function openItem(id: string) {
  pay.error.value = null;
  openedItemId.value = id;
}
/** „Bezahlt“ an einer Rate. Danach schließt die Ansicht, damit „Rückgängig“ und der neue Stand zu sehen sind. */
async function markPaymentPaid(paymentId: string) {
  const ok = await pay.run(async () => {
    if (!await payWithUndo(tripId, paymentId, meStore.me?.userId ?? '')) await load();
    return true;
  });
  if (ok) openedItemId.value = null;
}

async function doRemoveCost() {
  const item = toRemoveCost.value;
  if (!item) return;
  const ok = await removeCost.run(async () => { await api.removeCostItem(tripId, item.id); return true; });
  if (ok) { toRemoveCost.value = null; costSheet.value = false; openedItemId.value = null; await load(); }
}

/** Ausgabe löschen: sofort weg aus der Liste, auf dem Server erst nach der „Rückgängig“-Frist. */
function removeExpense(e: ExpenseDto) {
  openedExpenseId.value = null;
  const setHidden = (hide: boolean) => {
    const next = new Set(hiddenExpenses.value);
    if (hide) next.add(e.id); else next.delete(e.id);
    hiddenExpenses.value = next;
  };
  deleteWithUndo({
    label: e.description || 'Ausgabe',
    key: `expense:${e.id}`,
    hide: () => setHidden(true),
    restore: () => setHidden(false),
    commit: async () => { await api.removeExpense(tripId, e.id); await load(); setHidden(false); },
  });
}

/** Leeres Formular für eine Ausgabe; danach steht sie in der Liste darunter. */
async function addExpense() {
  await show('ausgaben');
  form.amount = '';
  form.description = '';
  form.payerId = meStore.me?.userId ?? detail.participants[0]?.userId ?? '';
  form.selected = detail.participants.map((p) => p.userId);
  expenseErrors.reset();
  add.error.value = null;
  adding.value = true;
}
useOpenNew(() => { if (detail.canEdit) void addExpense(); });
/** „+“ legt an, was der Reiter zeigt. */
const addsPlanned = computed(() => tab.value === 'geplant');
const addHere = () => (addsPlanned.value ? openCost(null) : void addExpense());
function addPayment() {
  if (costForm.payments.length < MAX_PAYMENTS) {
    costForm.payments.push({ date: todayIso(), amount: '', paid: false, paidOn: todayIso(), paidBy: '' });
  }
}

function toggle(id: string) {
  form.selected = form.selected.includes(id) ? form.selected.filter((x) => x !== id) : [...form.selected, id];
}
async function save() {
  if (!(await expenseErrors.validate())) return;
  const amount = parseAmount(form.amount);
  if (amount === null) return;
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
    <!-- „+“ steht neben dem Titel der Seite (TripLayout) -->
    <Teleport v-if="detail.canEdit" defer to="#trip-head-actions">
      <button
        type="button" class="btn-round" :aria-label="addsPlanned ? 'Geplante Kosten hinzufügen' : 'Ausgabe hinzufügen'"
        :disabled="addsPlanned && (budget?.items.length ?? 0) >= MAX_COST_ITEMS" @click="addHere"
      ><PlusIcon /></button>
    </Teleport>

    <SegmentedTabs v-model="tab" class="mt-4 lg:max-w-md" :tabs="COST_TABS" label="Kosten" prefix="cost" />
    <p v-if="loadError" role="alert" class="error-text">{{ loadError }}</p>

    <div id="cost-panel" role="tabpanel" :aria-labelledby="`cost-tab-${tab}`">
      <!-- Bis die Zahlen da sind, hält ein Platzhalter die Höhe, damit nichts nach unten springt (CLS). -->
      <div v-if="!budget" class="mt-4 min-h-[40rem]" role="status" :aria-busy="!loadError"><span v-if="!loadError" class="sr-only">Kosten werden geladen …</span></div>
      <CostsPlanned
        v-else-if="tab === 'geplant'" :budget="budget" :currency="tripCurrency" :balance="myBalance" :transfers="transfers"
        :can-edit="detail.canEdit" @open="openItem" @add="openCost(null)" @settle="show('ausgleich')"
      />
      <CostsExpenses
        v-else-if="tab === 'ausgaben'" :expenses="visibleExpenses" :currency="tripCurrency" :can-edit="detail.canEdit"
        @open="openedExpenseId = $event" @remove="removeExpense" @add="addExpense"
      />
      <CostsSettlement
        v-else :split="split" :transfers="transfers" :balance="myBalance" :currency="tripCurrency" :can-edit="detail.canEdit"
        :pending="settle.pending.value" :error="settle.error.value" @paid="settleTransfer"
      />
    </div>

    <CostItemSheet
      v-if="openedItem" :item="openedItem" :currency="tripCurrency" :can-edit="detail.canEdit" :paying="pay.pending.value" :error="pay.error.value"
      @close="openedItemId = null" @edit="openCost(openedItem)" @pay="markPaymentPaid"
    />
    <ExpenseSheet
      v-if="openedExpense" :expense="openedExpense" :currency="tripCurrency" :can-edit="detail.canEdit"
      @close="openedExpenseId = null" @remove="removeExpense(openedExpense)"
    />

    <Sheet v-if="adding" form title="Neue Ausgabe" @close="adding = false">
      <FormBody submit-label="Hinzufügen" :errors="expenseErrors" :error="add.error.value" :pending="add.pending.value" @submit="save">
        <FormField v-slot="{ attrs }" name="amount" label="Betrag">
          <input v-bind="attrs" v-model="form.amount" data-autofocus inputmode="decimal" placeholder="z. B. 12,50" class="field num" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="description" label="Wofür?" optional>
          <input v-bind="attrs" v-model="form.description" placeholder="z. B. Abendessen" class="field" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="payer" label="Bezahlt von">
          <select v-bind="attrs" v-model="form.payerId" class="field">
            <option v-for="p in detail.participants" :key="p.userId" :value="p.userId">{{ detail.nameOf(p.userId) }}</option>
          </select>
        </FormField>
        <FormField group name="participants" label="Aufteilen auf">
          <ul class="group">
            <li v-for="p in detail.participants" :key="p.userId">
              <button type="button" class="row w-full text-left" :aria-pressed="form.selected.includes(p.userId)" @click="toggle(p.userId)">
                <span class="flex-1">{{ detail.nameOf(p.userId) }}</span>
                <svg v-if="form.selected.includes(p.userId)" width="16" height="12" viewBox="0 0 16 12" fill="none" class="text-accent" aria-hidden="true"><path d="M1.5 6.5l4 4L14.5 1.5" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
              </button>
            </li>
          </ul>
        </FormField>
      </FormBody>
    </Sheet>

    <!-- Geplante Kosten (#26): neu oder bearbeiten – Beträge, Kurs und Zahlungen -->
    <Sheet v-if="costSheet" form :title="editing ? 'Kosten bearbeiten' : 'Geplante Kosten'" @close="costSheet = false">
      <FormBody
        :submit-label="editing ? 'Änderungen sichern' : 'Hinzufügen'" :errors="costErrors" :error="saveCost.error.value"
        :pending="saveCost.pending.value" @submit="saveCostItem"
      >
        <FormField v-slot="{ attrs }" name="title" label="Titel">
          <input v-bind="attrs" v-model="costForm.title" :data-autofocus="editing ? undefined : ''" placeholder="z. B. Hotel, Flug, Mietwagen" class="field" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="category" label="Kategorie">
          <select v-bind="attrs" v-model="costForm.category" class="field">
            <option v-for="c in COST_CATEGORIES" :key="c" :value="c">{{ CATEGORY_LABELS[c] }}</option>
          </select>
        </FormField>
        <div class="grid grid-cols-2 items-start gap-3">
          <FormField v-slot="{ attrs }" name="estimate" label="Geschätzt" tip="costsEstimated">
            <input v-bind="attrs" v-model="costForm.estimate" inputmode="decimal" placeholder="z. B. 1.200,00" class="field num" autocomplete="off" />
          </FormField>
          <FormField v-slot="{ attrs }" name="actual" label="Gebucht" tip="costsBooked">
            <input v-bind="attrs" v-model="costForm.actual" inputmode="decimal" placeholder="z. B. 1.150,00" class="field num" autocomplete="off" />
          </FormField>
        </div>
        <p class="row-sub -mt-2">Einer der beiden Beträge genügt.</p>

        <MoreFields sub="Verteilung, Zahlungen, Währung" :open="editing !== null && hasCostExtras">
          <FormField group name="split" label="Verteilung" tip="costsSplitMode">
            <div class="grid grid-cols-2 gap-2">
              <button type="button" class="pick-btn" :aria-pressed="costForm.splitMode === 'EQUAL'" @click="costForm.splitMode = 'EQUAL'">Gleichmäßig</button>
              <button type="button" class="pick-btn" :aria-pressed="costForm.splitMode === 'SHARES'" @click="costForm.splitMode = 'SHARES'">Mit Anteilen</button>
            </div>
          </FormField>
          <template v-if="costForm.splitMode === 'SHARES'">
            <!-- Anteile je Teilnehmer (#27): leer heißt, diese Person trägt nichts von der Position -->
            <div class="card grid grid-cols-1 gap-3 p-4">
              <div v-for="participant in detail.participants" :key="participant.userId" class="flex items-end gap-3">
                <FormField v-slot="{ attrs }" class="flex-1" :name="`weight-${participant.userId}`" :label="detail.nameOf(participant.userId) === 'Du' ? 'Dein Anteil' : `Anteil von ${detail.nameOf(participant.userId)}`">
                  <input v-bind="attrs" v-model="costForm.weights[participant.userId]" inputmode="numeric" placeholder="0" class="field num" autocomplete="off" />
                </FormField>
                <!-- rechts der Betrag, der bei den aktuellen Eingaben auf diese Person entfällt -->
                <span class="num w-24 shrink-0 pb-3 text-right font-semibold">{{ previewOf(participant.userId) }}</span>
              </div>
            </div>
            <p class="row-sub -mt-2">Anteile verhalten sich zueinander, zum Beispiel 2 : 1. Ohne Anteil zahlt diese Person nichts davon.</p>
          </template>

          <FormField group name="payments" label="Zahlungen" tip="costsPayments">
            <div class="grid grid-cols-1 gap-3">
              <div v-for="(p, i) in costForm.payments" :key="i" class="card grid grid-cols-1 gap-3 p-4">
                <div class="grid grid-cols-2 items-start gap-3">
                  <FormField v-slot="{ attrs }" :name="`payment-${i}-date`" label="Fällig am" :full-label="`Zahlung ${i + 1}: Fällig am`">
                    <DateField v-bind="attrs" v-model="p.date" :title="`Zahlung ${i + 1}: Fällig am`" variant="field" />
                  </FormField>
                  <FormField v-slot="{ attrs }" :name="`payment-${i}-amount`" label="Betrag" :full-label="`Zahlung ${i + 1}: Betrag`">
                    <input v-bind="attrs" v-model="p.amount" inputmode="decimal" placeholder="z. B. 250,00" class="field num" autocomplete="off" />
                  </FormField>
                </div>
                <div v-if="p.paid" class="grid grid-cols-2 items-start gap-3">
                  <FormField v-slot="{ attrs }" :name="`payment-${i}-paidOn`" label="Bezahlt am" :full-label="`Zahlung ${i + 1}: Bezahlt am`">
                    <DateField v-bind="attrs" v-model="p.paidOn" :title="`Zahlung ${i + 1}: Bezahlt am`" variant="field" />
                  </FormField>
                  <FormField v-slot="{ attrs }" :name="`payment-${i}-paidBy`" label="Bezahlt von" :full-label="`Zahlung ${i + 1}: Bezahlt von`">
                    <select v-bind="attrs" v-model="p.paidBy" class="field">
                      <option value="">–</option>
                      <option v-for="participant in detail.participants" :key="participant.userId" :value="participant.userId">{{ detail.nameOf(participant.userId) }}</option>
                    </select>
                  </FormField>
                </div>
                <div class="-my-2 flex min-h-[44px] flex-wrap items-center gap-x-3 text-[0.9375rem]">
                  <label class="flex min-h-[44px] items-center gap-2">
                    <input v-model="p.paid" type="checkbox" class="h-5 w-5" />
                    <span>bezahlt</span>
                  </label>
                  <InfoTip term="costsPaymentPaid" />
                  <button type="button" class="btn-plain -mr-2 ml-auto text-danger" @click="costForm.payments.splice(i, 1)">Entfernen<span class="sr-only">: Zahlung {{ i + 1 }}</span></button>
                </div>
              </div>
              <button type="button" class="btn btn-tinted btn-block" :disabled="costForm.payments.length >= MAX_PAYMENTS" @click="addPayment">
                {{ costForm.payments.length ? 'Weitere Zahlung' : 'Zahlung hinzufügen' }}
              </button>
            </div>
          </FormField>

          <FormField v-if="costForm.actual || costForm.bookedBy" v-slot="{ attrs }" name="bookedBy" label="Gebucht von" tip="costsBookedBy">
            <select v-bind="attrs" v-model="costForm.bookedBy" class="field">
              <option value="">–</option>
              <option v-for="p in detail.participants" :key="p.userId" :value="p.userId">{{ detail.nameOf(p.userId) }}</option>
            </select>
          </FormField>
          <FormField v-slot="{ attrs }" name="currency" label="Währung">
            <select v-bind="attrs" v-model="costForm.currency" class="field">
              <option v-for="c in currencyOptions" :key="c" :value="c">{{ c }}</option>
            </select>
          </FormField>
          <FormField v-if="foreignCurrency" v-slot="{ attrs }" name="exchangeRate" :label="`Kurs: 1 ${costForm.currency} in ${tripCurrency}`" tip="costsRate">
            <input v-bind="attrs" v-model="costForm.exchangeRate" inputmode="decimal" placeholder="z. B. 0,92" class="field num" autocomplete="off" />
            <RateSuggestion :from="costForm.currency" :to="tripCurrency" @apply="costForm.exchangeRate = $event" />
          </FormField>
        </MoreFields>
        <button v-if="editing" type="button" class="btn btn-plain btn-block text-danger" @click="toRemoveCost = editing">Geplante Kosten löschen</button>
      </FormBody>
    </Sheet>
    <ConfirmSheet
      v-if="toRemoveCost"
      title="Geplante Kosten löschen?"
      :message="`„${toRemoveCost.title}“ (${money(toRemoveCost.totalInTripCurrency)}) wird mit allen Zahlungen entfernt.`"
      confirm-label="Löschen"
      :pending="removeCost.pending.value"
      :error="removeCost.error.value"
      @confirm="doRemoveCost"
      @close="toRemoveCost = null; removeCost.error.value = null"
    />
  </div>
</template>
