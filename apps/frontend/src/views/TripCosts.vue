<script setup lang="ts">
import { sortExpenses } from '../lib/listOrder';
import DateField from '../components/DateField.vue';
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { api, type BalanceDto, type BudgetDto, type CostItemDto, type CostSplitDto, type ExpenseDto, type SettlementDto, type TransferDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useMeStore } from '../stores/me';
import { useAction } from '../lib/useAction';
import { useOpenNew } from '../lib/useOpenNew';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, formatMoney, parseAmount, todayIso } from '../lib/format';
import { CATEGORY_LABELS, COST_CATEGORIES, MAX_COST_ITEMS, MAX_PAYMENTS, costItemInput, emptyForm, formOf, markNextPaymentPaid, toInput, type CostItemForm } from '../lib/budget';
import { COMMON_CURRENCIES } from '../lib/accommodation';
import { differenceLabel, splitLabel, splitPreview } from '../lib/costSplit';
import RateSuggestion from '../components/RateSuggestion.vue';
import Sheet from '../components/Sheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import { deleteEpoch, deleteWithUndo, isPendingDelete, offerUndo } from '../lib/undoDelete';
import { vSwipe } from '../lib/swipe';
import InfoTip from '../components/InfoTip.vue';
import { displayCurrency, ensureRate, moneyWithDisplay } from '../lib/displayCurrency';

const route = useRoute();
const detail = useTripDetailStore();
const meStore = useMeStore();
const tripId = String(route.params.id);

const expenses = ref<ExpenseDto[]>([]);
const balances = ref<BalanceDto[]>([]);
const settlements = ref<SettlementDto[]>([]);
// Wer trägt was (#27): Soll, gezahlt, offen und Differenz je Person über Kostenpositionen und Ausgaben
const split = ref<CostSplitDto | null>(null);
const loadError = ref<string | null>(null);
const adding = ref(false);
const add = useAction();
const settle = useAction();
const hiddenExpenses = ref<Set<string>>(new Set());
const visibleExpenses = computed(() => sortExpenses(expenses.value.filter((e) => !hiddenExpenses.value.has(e.id) && !isPendingDelete(`expense:${e.id}`))));
const form = reactive({ amount: '', description: '', payerId: '', selected: [] as string[] });

// Reisekosten je Buchung (#26): Budget in Reiserwährung, Positionen mit Zahlungen.
const budget = ref<BudgetDto | null>(null);
const costSheet = ref(false);
const editing = ref<CostItemDto | null>(null);
const costForm = reactive<CostItemForm>(emptyForm('EUR', todayIso()));
const saveCost = useAction();
const payNext = useAction();
const removeCost = useAction();
const toRemoveCost = ref<CostItemDto | null>(null);
const tripCurrency = computed(() => detail.trip?.currency ?? 'EUR');
const currencyOptions = computed(() => [tripCurrency.value, ...COMMON_CURRENCIES.filter((c) => c !== tripCurrency.value)]);
const foreignCurrency = computed(() => costForm.currency !== tripCurrency.value);
/** Beim Anlegen zuerst nur das Wichtigste; „Weitere Angaben“ klappt auf. Beim Bearbeiten öffnet sich, was schon ausgefüllt ist. */
const moreOpen = ref(false);
const hasCostExtras = computed(() => costForm.currency !== tripCurrency.value || !!costForm.exchangeRate.trim()
  || !!costForm.bookedBy || costForm.payments.length > 0);
const showCostExtras = computed(() => moreOpen.value || (editing.value !== null && hasCostExtras.value));

// Anzeigewährung (#110): Beträge in Reisewährung, bei fremder Währung mit Gegenwert („≈ …“)
const money = (n: number) => moneyWithDisplay(n, detail.trip?.currency ?? 'EUR');
watch([() => detail.trip?.currency, displayCurrency], ([c]) => { void ensureRate(c); }, { immediate: true });
// Die Ausgleichsliste deckt beide Quellen ab; ohne sie (älterer Server) gelten die Ausgleichsvorschläge der Ausgaben
const transfers = computed(() => split.value?.transfers ?? settlements.value);
const myPerson = computed(() => split.value?.persons.find((p) => p.userId === meStore.me?.userId));
const myBalance = computed(() => myPerson.value?.difference ?? balances.value.find((b) => b.userId === meStore.me?.userId)?.balance ?? 0);
const participantIds = computed(() => detail.participants.map((p) => p.userId));
const splitLabelOf = (item: CostItemDto) => splitLabel(item, participantIds.value);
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

// „Als bezahlt markieren“: Gegenbuchung – der Schuldner zahlt den Betrag für den Empfänger.
async function markPaid(t: TransferDto) {
  const names = `${detail.nameOf(t.from)} → ${detail.nameOf(t.to)}`;
  const added = await settle.run(() =>
    api.addExpense(tripId, { amount: t.amount, description: `Ausgleich ${names}`, payerId: t.from, participants: [t.to] }));
  if (added) offerUndo(`Ausgleich ${names} eingetragen`, () => api.removeExpense(tripId, added.id));
}

function openCost(item: CostItemDto | null) {
  editing.value = item;
  Object.assign(costForm, item ? formOf(item) : emptyForm(tripCurrency.value, todayIso()));
  moreOpen.value = false;
  saveCost.error.value = null;
  costSheet.value = true;
}

async function saveCostItem() {
  const result = toInput(costForm, tripCurrency.value);
  const input = result.input;
  if (!input) { saveCost.error.value = result.error ?? 'Die Eingaben sind unvollständig.'; return; }
  const ok = await saveCost.run(async () => {
    if (editing.value) await api.replaceCostItem(tripId, editing.value.id, input);
    else await api.addCostItem(tripId, input);
    return true;
  });
  if (ok) { costSheet.value = false; await load(); }
}

/** „Bezahlt“ an einer Position: die nächste fällige Zahlung wird als geleistet markiert. */
async function markNextPaid(item: CostItemDto) {
  const input = markNextPaymentPaid(item, todayIso(), meStore.me?.userId ?? '');
  if (!input) return;
  const ok = await payNext.run(async () => { await api.replaceCostItem(tripId, item.id, input); return true; });
  if (ok) offerUndo(`${item.title}: Zahlung als bezahlt markiert`, () => api.replaceCostItem(tripId, item.id, costItemInput(item)));
}

async function doRemoveCost() {
  const item = toRemoveCost.value;
  if (!item) return;
  const ok = await removeCost.run(async () => { await api.removeCostItem(tripId, item.id); return true; });
  if (ok) { toRemoveCost.value = null; costSheet.value = false; await load(); }
}

/** Ausgabe löschen: sofort weg aus der Liste, auf dem Server erst nach der „Rückgängig“-Frist. */
function removeExpense(e: ExpenseDto) {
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

function open() {
  form.amount = '';
  form.description = '';
  form.payerId = meStore.me?.userId ?? detail.participants[0]?.userId ?? '';
  form.selected = detail.participants.map((p) => p.userId);
  add.error.value = null;
  adding.value = true;
}
useOpenNew(() => { if (detail.canEdit) open(); });
function addPayment() {
  if (costForm.payments.length < MAX_PAYMENTS) {
    costForm.payments.push({ date: todayIso(), amount: '', paid: false, paidOn: todayIso(), paidBy: '' });
  }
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

    <!-- Reisekosten (#26): Summen in Reiserwährung, Kategorien und Positionen mit nächster Zahlung -->
    <template v-if="budget">
      <div class="card mt-5 p-5">
        <p class="row-sub uppercase tracking-wide flex flex-wrap items-center gap-x-1.5">Reisekosten<InfoTip term="costsTotal" /></p>
        <p class="num mt-1 text-[2.125rem] font-bold leading-none tracking-tight">{{ money(budget.total.total) }}</p>
        <div class="mt-4 grid grid-cols-2 gap-4">
          <div><p class="num text-[1.25rem] font-semibold">{{ money(budget.total.paid) }}</p><p class="row-sub flex flex-wrap items-center gap-x-1.5">bezahlt<InfoTip term="costsPaid" /></p></div>
          <div><p class="num text-[1.25rem] font-semibold">{{ money(budget.total.open) }}</p><p class="row-sub flex flex-wrap items-center gap-x-1.5">noch offen<InfoTip term="costsOpen" /></p></div>
        </div>
        <p v-if="budget.total.booked > 0" class="row-sub mt-4 flex flex-wrap items-center gap-x-1.5">Davon gebucht {{ money(budget.total.booked) }}<InfoTip v-if="budget.total.total - budget.total.booked <= 0" term="costsSplit" /></p>
        <p v-if="budget.total.total - budget.total.booked > 0" class="row-sub flex flex-wrap items-center gap-x-1.5">Davon geschätzt {{ money(budget.total.total - budget.total.booked) }}<InfoTip term="costsSplit" /></p>
      </div>

      <template v-if="budget.categories.length">
        <p class="section-label">Nach Kategorie</p>
        <ul class="group">
          <li v-for="c in budget.categories" :key="c.category" class="row">
            <span class="min-w-0 flex-1 truncate">{{ CATEGORY_LABELS[c.category] }}</span>
            <span class="num shrink-0 font-medium">{{ money(c.total) }}</span>
          </li>
        </ul>
      </template>

      <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Kostenpositionen<InfoTip term="costsItems" /></p>
      <ul class="group">
        <li v-for="item in budget.items" :key="item.id">
          <component
            :is="detail.canEdit ? 'button' : 'div'"
            class="row w-full text-left"
            :class="detail.canEdit ? 'active:bg-fill' : ''"
            @click="detail.canEdit && openCost(item)"
          >
            <div class="min-w-0 flex-1">
              <p class="line-clamp-2">{{ item.title }}</p>
              <!-- umbricht statt abzuschneiden: am Handy ging die Verteilung („gleichmäßig“, „Anteile 2 : 1“) an der Ellipsis verloren -->
              <p class="row-sub break-words">
                {{ CATEGORY_LABELS[item.category] }} · {{ money(item.totalInTripCurrency) }}<span v-if="item.currency !== tripCurrency"> ({{ formatMoney(item.actual ?? item.estimate ?? 0, item.currency) }})</span> · {{ splitLabelOf(item) }}
              </p>
            </div>
            <div class="shrink-0 text-right">
              <p class="num font-semibold">{{ item.openInTripCurrency > 0 ? money(item.openInTripCurrency) : 'bezahlt' }}</p>
              <!-- Der rechte Betrag ist der noch offene Rest; ohne diese Zeile liest er sich als Gesamtpreis -->
              <p v-if="item.openInTripCurrency > 0" class="row-sub">noch offen<span v-if="!detail.canEdit && item.nextDueDate"> · fällig {{ formatDate(item.nextDueDate, true) }}</span></p>
            </div>
            <span v-if="detail.canEdit" class="sr-only">, bearbeiten</span>
          </component>
          <!-- Aktion bewusst als eigene Schaltfläche unter der Zeile: ein blaues „Bezahlt“ in der Zeile las sich als Status -->
          <div v-if="detail.canEdit && item.nextDueDate" class="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 pb-3">
            <button
              class="btn btn-tinted"
              :aria-label="`Als bezahlt markieren – ${item.title}, nächste Zahlung am ${formatDate(item.nextDueDate, true)}`"
              :disabled="payNext.pending.value"
              @click="markNextPaid(item)"
            >
              Als bezahlt markieren
            </button>
            <span class="row-sub">nächste Zahlung fällig {{ formatDate(item.nextDueDate, true) }}</span>
            <InfoTip term="costsMarkPaid" />
          </div>
        </li>
        <li v-if="!budget.items.length" class="row row-sub">{{ detail.canEdit ? 'Noch keine Kostenpositionen – leg die erste an, zum Beispiel Flug oder Hotel.' : 'Noch keine Kostenpositionen.' }}</li>
      </ul>
      <p v-if="payNext.error.value" class="error-text">{{ payNext.error.value }}</p>
      <button
        v-if="detail.canEdit"
        class="btn btn-primary btn-block mt-4"
        :disabled="budget.items.length >= MAX_COST_ITEMS"
        @click="openCost(null)"
      >
        Kostenposition hinzufügen
      </button>
    </template>

    <!-- Bis die Zahlen da sind, hält ein Platzhalter die Höhe, damit Saldo und Listen nicht nach unten springen (CLS). -->
    <div v-if="!budget && !loadError" class="mt-5 min-h-[40rem]" role="status" aria-busy="true"><span class="sr-only">Kosten werden geladen …</span></div>
    <template v-else>
    <!-- Eigener Saldo -->
    <div class="card mt-5 p-5">
      <p class="row-sub uppercase tracking-wide flex flex-wrap items-center gap-x-1.5">Dein Saldo<InfoTip term="costsBalance" /></p>
      <p class="num mt-1 text-[2.125rem] font-bold leading-none tracking-tight" :class="myBalance > 0.004 ? 'text-success' : myBalance < -0.004 ? 'text-danger' : ''">
        {{ money(Math.abs(myBalance)) }}
      </p>
      <p class="row-sub mt-1">
        {{ myBalance > 0.004 ? 'Du bekommst noch Geld zurück' : myBalance < -0.004 ? 'Du schuldest noch Geld' : 'Alles ausgeglichen' }}
      </p>
    </div>

    <!-- Wer trägt was (#27): je Person Soll, gezahlt, offen und Differenz – die Differenzen ergeben zusammen null -->
    <template v-if="split && split.persons.length">
      <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Wer trägt was<InfoTip term="costsSplitPersons" /></p>
      <ul class="group">
        <!-- Oben Name und die eine Zahl, auf die es ankommt (Differenz); darunter die Herleitung über die volle Breite.
             Vorher stand die Differenz in einer eigenen Spalte, und die Herleitung brach mitten in Beträgen um (#87). -->
        <li v-for="p in split.persons" :key="p.userId" class="row !block">
          <div class="flex items-baseline justify-between gap-3">
            <p class="min-w-0 truncate">{{ p.userId === meStore.me?.userId ? 'Du' : detail.nameOf(p.userId) }}</p>
            <p class="shrink-0 text-right">
              <span class="num font-semibold" :class="p.difference > 0.004 ? 'text-success' : p.difference < -0.004 ? 'text-danger' : ''">{{ money(Math.abs(p.difference)) }}</span>
              <span class="row-sub ml-1">{{ differenceLabel(p.difference) }}</span>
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
      <!-- Als Flusstext (kein Flex): sonst fiel das Zeichen am Handy allein in eine Zeile, und die aufgeklappte Erklärung
           schob sich zwischen Zeichen und Text, weil sie im Baustein nach dem Zeichen steht -->
      <div class="row-sub">Differenz = gezahlt abzüglich des Anteils am bereits Bezahlten. <InfoTip term="costsDifference" /></div>
    </template>

    <template v-if="transfers.length">
      <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">So gleicht ihr aus<InfoTip term="costsSettlement" /></p>
      <ul class="group">
        <li v-for="(s, i) in transfers" :key="i" class="row">
          <!-- Namen bleiben jeweils in einem Stück, umgebrochen wird nur hinter dem Pfeil – sonst zerfiel „Clara Vogt → Ben Roth“ am Telefon in vier Zeilen -->
          <span class="min-w-0 flex-1 break-words"><span class="whitespace-nowrap">{{ detail.nameOf(s.from) }}&nbsp;→</span> <span class="whitespace-nowrap">{{ detail.nameOf(s.to) }}</span></span>
          <span class="num font-semibold">{{ money(s.amount) }}</span>
          <button v-if="detail.canEdit" class="btn-plain -mr-1 shrink-0 !px-1 font-semibold" :disabled="settle.pending.value" @click="markPaid(s)">Bezahlt</button>
        </li>
      </ul>
      <p v-if="settle.error.value" class="error-text">{{ settle.error.value }}</p>
    </template>

    <p class="section-label mb-3 flex flex-wrap items-center gap-x-1.5">Ausgaben<InfoTip term="costsExpenses" /></p>
    <ul class="group">
      <li v-for="e in visibleExpenses" :key="e.id" v-swipe="detail.canEdit ? { left: () => removeExpense(e) } : {}">
        <component
          :is="detail.canEdit ? 'button' : 'div'"
          class="row w-full text-left"
          :class="detail.canEdit ? 'active:bg-fill' : ''"
          @click="detail.canEdit && removeExpense(e)"
        >
          <div class="min-w-0 flex-1">
            <p class="break-words">{{ e.description || 'Ausgabe' }}</p>
            <p class="row-sub break-words">{{ e.payerId === meStore.me?.userId ? 'Du hast' : `${detail.nameOf(e.payerId)} hat` }} bezahlt<span v-if="e.date"> · {{ formatDate(e.date) }}</span> · für {{ e.participants.length }}</p>
          </div>
          <span class="num font-medium">{{ money(e.amount) }}</span>
          <span v-if="detail.canEdit" class="sr-only">, löschen</span>
        </component>
      </li>
      <li v-if="!visibleExpenses.length" class="row row-sub">Noch keine Ausgaben</li>
    </ul>
    <button v-if="detail.canEdit" class="btn btn-primary btn-block mt-4" @click="open">Ausgabe hinzufügen</button>
    </template>

    <Sheet v-if="adding" title="Neue Ausgabe" @close="adding = false">
      <form class="mt-2" @submit.prevent="save">
        <div class="group">
          <input v-model="form.amount" data-autofocus aria-label="Betrag" inputmode="decimal" placeholder="Betrag, z. B. 12,50" class="field num" />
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
        <p v-if="add.error.value" role="alert" class="error-text !mx-0">{{ add.error.value }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="add.pending.value || !form.amount || !form.selected.length">Speichern</button>
      </form>
    </Sheet>

    <!-- Kostenposition (#26): neu oder bearbeiten – Beträge, Kurs und geplante Zahlungen -->
    <Sheet v-if="costSheet" :title="editing ? 'Kostenposition bearbeiten' : 'Neue Kostenposition'" @close="costSheet = false">
      <form class="mt-2 grid gap-3" @submit.prevent="saveCostItem">
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Kategorie</span>
          <select v-model="costForm.category" class="field">
            <option v-for="c in COST_CATEGORIES" :key="c" :value="c">{{ CATEGORY_LABELS[c] }}</option>
          </select>
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Titel</span>
          <input v-model="costForm.title" :data-autofocus="editing ? undefined : ''" placeholder="Wofür, z. B. Hotel, Flug, Mietwagen" class="field" autocomplete="off" />
        </label>
        <div class="grid grid-cols-1 gap-x-2 sm:grid-cols-2">
          <div class="block">
            <div class="mb-1 flex flex-wrap items-center gap-x-1.5">
              <label for="cost-estimate" class="text-[0.8125rem] font-medium">Geschätzt <span class="row-sub">· optional</span></label>
              <InfoTip term="costsEstimated" />
            </div>
            <input id="cost-estimate" v-model="costForm.estimate" inputmode="decimal" placeholder="z. B. 1.200,00" class="field num" autocomplete="off" />
          </div>
          <div class="block">
            <div class="mb-1 flex flex-wrap items-center gap-x-1.5">
              <label for="cost-actual" class="text-[0.8125rem] font-medium">Gebucht <span class="row-sub">· optional</span></label>
              <InfoTip term="costsBooked" />
            </div>
            <input id="cost-actual" v-model="costForm.actual" inputmode="decimal" placeholder="z. B. 1.150,00" class="field num" autocomplete="off" />
          </div>
        </div>
        <button
          type="button" class="btn-plain justify-self-start -ml-2" :aria-expanded="showCostExtras"
          aria-controls="cost-extras" @click="moreOpen = !moreOpen"
        >{{ showCostExtras ? 'Weitere Angaben ausblenden' : 'Weitere Angaben (Währung, Kurs, Gebucht von, Zahlungen)' }}</button>
        <div id="cost-extras" v-if="showCostExtras" class="grid gap-3">
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Währung</span>
          <select v-model="costForm.currency" class="field">
            <option v-for="c in currencyOptions" :key="c" :value="c">{{ c }}</option>
          </select>
        </label>
        <div v-if="foreignCurrency" class="block">
          <div class="mb-1 flex flex-wrap items-center gap-x-1.5">
            <label for="cost-rate" class="text-[0.8125rem] font-medium">Kurs: 1 {{ costForm.currency }} in {{ tripCurrency }}</label>
            <InfoTip term="costsRate" />
          </div>
          <input id="cost-rate" v-model="costForm.exchangeRate" inputmode="decimal" placeholder="z. B. 0,92" class="field num" autocomplete="off" />
          <RateSuggestion :from="costForm.currency" :to="tripCurrency" @apply="costForm.exchangeRate = $event" />
        </div>
        <div v-if="costForm.actual" class="block">
          <div class="mb-1 flex flex-wrap items-center gap-x-1.5">
            <label for="cost-booked-by" class="text-[0.8125rem] font-medium">Gebucht von</label>
            <InfoTip term="costsBookedBy" />
          </div>
          <select id="cost-booked-by" v-model="costForm.bookedBy" class="field">
            <option value="">–</option>
            <option v-for="p in detail.participants" :key="p.userId" :value="p.userId">{{ detail.nameOf(p.userId) }}</option>
          </select>
        </div>
        </div>
        <p class="section-label !mx-4 mb-2 flex flex-wrap items-center gap-x-1.5">Verteilung<InfoTip term="costsSplitMode" /></p>
        <ul class="group">
          <li>
            <button type="button" class="row w-full text-left" :aria-pressed="costForm.splitMode === 'EQUAL'" @click="costForm.splitMode = 'EQUAL'">
              <span class="flex-1">Gleichmäßig auf alle</span>
              <svg v-if="costForm.splitMode === 'EQUAL'" width="16" height="12" viewBox="0 0 16 12" fill="none" class="text-accent" aria-hidden="true"><path d="M1.5 6.5l4 4L14.5 1.5" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
            </button>
          </li>
          <li>
            <button type="button" class="row w-full text-left" :aria-pressed="costForm.splitMode === 'SHARES'" @click="costForm.splitMode = 'SHARES'">
              <span class="flex-1">Mit Anteilen</span>
              <svg v-if="costForm.splitMode === 'SHARES'" width="16" height="12" viewBox="0 0 16 12" fill="none" class="text-accent" aria-hidden="true"><path d="M1.5 6.5l4 4L14.5 1.5" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
            </button>
          </li>
        </ul>
        <template v-if="costForm.splitMode === 'SHARES'">
          <!-- Anteile je Teilnehmer (#27): leer heißt, diese Person trägt nichts von der Position -->
          <ul class="group">
            <li v-for="participant in detail.participants" :key="participant.userId" class="row gap-2">
              <label class="min-w-0 flex-1">
                <span class="mb-1 block text-[0.8125rem] font-medium">Anteil von {{ detail.nameOf(participant.userId) }}</span>
                <input v-model="costForm.weights[participant.userId]" :aria-label="`Anteil von ${detail.nameOf(participant.userId)}`" inputmode="numeric" placeholder="0" class="field num" autocomplete="off" />
              </label>
              <!-- rechts der Betrag, der bei den aktuellen Eingaben auf diese Person entfällt -->
              <span class="num w-28 shrink-0 self-center text-right font-semibold">{{ previewOf(participant.userId) }}</span>
            </li>
          </ul>
          <p class="row-sub">Anteile verhalten sich zueinander, zum Beispiel 2 : 1. Ohne Anteil zahlt diese Person von der Position nichts.</p>
        </template>
        <div v-if="showCostExtras">
        <p class="section-label !mx-4 mb-2 flex flex-wrap items-center gap-x-1.5">Zahlungen<InfoTip term="costsPayments" /></p>
        <ul class="group">
          <li v-for="(p, i) in costForm.payments" :key="i" class="row gap-2">
            <div class="min-w-0 flex-1">
              <div class="grid grid-cols-2 gap-x-2">
                <label class="block">
                  <span class="mb-1 block text-[0.8125rem] font-medium">Fällig am</span>
                  <DateField v-model="p.date" :title="`Zahlung ${i + 1}: fällig am`" variant="field" />
                </label>
                <label class="block">
                  <span class="mb-1 block text-[0.8125rem] font-medium">Betrag</span>
                  <input v-model="p.amount" :aria-label="`Zahlung ${i + 1}: Betrag`" inputmode="decimal" placeholder="z. B. 250,00" class="field num !px-0" />
                </label>
              </div>
              <div class="flex min-h-[44px] flex-wrap items-center gap-x-3 text-[0.9375rem]">
                <label class="flex items-center gap-2">
                  <input v-model="p.paid" type="checkbox" class="h-5 w-5" />
                  <span>bezahlt</span>
                </label>
                <InfoTip term="costsPaymentPaid" />
              </div>
              <div v-if="p.paid" class="grid grid-cols-1 gap-x-2 sm:grid-cols-2">
                <label class="block">
                  <span class="mb-1 block text-[0.8125rem] font-medium">Bezahlt am</span>
                  <DateField v-model="p.paidOn" :title="`Zahlung ${i + 1}: bezahlt am`" variant="field" />
                </label>
                <label class="block">
                  <span class="mb-1 block text-[0.8125rem] font-medium">Bezahlt von</span>
                  <select v-model="p.paidBy" :aria-label="`Zahlung ${i + 1}: bezahlt von`" class="field !px-0">
                    <option value="">–</option>
                    <option v-for="participant in detail.participants" :key="participant.userId" :value="participant.userId">{{ detail.nameOf(participant.userId) }}</option>
                  </select>
                </label>
              </div>
            </div>
            <button type="button" class="btn-plain -mr-1 shrink-0 !px-1 text-danger" :aria-label="`Zahlung ${i + 1} entfernen`" @click="costForm.payments.splice(i, 1)">
              <span class="text-[1.125rem] leading-none" aria-hidden="true">✕</span>
            </button>
          </li>
        </ul>
        <div class="p-3">
          <button type="button" class="btn btn-tinted btn-block" :disabled="costForm.payments.length >= MAX_PAYMENTS" @click="addPayment">Weitere Zahlung</button>
        </div>
        </div>
        <p v-if="saveCost.error.value" role="alert" class="error-text !mx-0">{{ saveCost.error.value }}</p>
        <button type="submit" class="btn btn-primary btn-block mt-4" :disabled="saveCost.pending.value || !costForm.title.trim()">Speichern</button>
        <button v-if="editing" type="button" class="btn btn-plain btn-block mt-2 text-danger" @click="toRemoveCost = editing">Position löschen</button>
      </form>
    </Sheet>
    <ConfirmSheet
      v-if="toRemoveCost"
      title="Kostenposition löschen?"
      :message="`„${toRemoveCost.title}“ (${money(toRemoveCost.totalInTripCurrency)}) wird mit seinen Zahlungen aus dem Budget entfernt.`"
      confirm-label="Löschen"
      :pending="removeCost.pending.value"
      :error="removeCost.error.value"
      @confirm="doRemoveCost"
      @close="toRemoveCost = null; removeCost.error.value = null"
    />
  </div>
</template>
