<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import {
  api, type AccommodationOptionDto, type AccommodationOptionInput, type Board, type OptionStatus, type PriceUnit,
} from '../api/client';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import PlaceSearch from '../components/PlaceSearch.vue';
import Sheet from '../components/Sheet.vue';
import {
  BOARD_LABELS, COMMON_CURRENCIES, OPTION_STATUSES, OPTION_STATUS_LABELS, PRICE_UNIT_LABELS, checkedPrice,
  parseRate, SORT_LABELS, sortOptions, statusChipClass, type SortDir, type SortKey,
} from '../lib/accommodation';
import { formatDate, formatMoney, parseAmount } from '../lib/format';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import type { Place } from '../lib/weather';
import { useTripDetailStore } from '../stores/tripDetail';

// Unterkunfts-Optionen (#19): sammeln, in Reiserwährung vergleichen, auswählen. Lesen dürfen alle
// Teilnehmer, ändern OWNER und EDITOR – die Bedienelemente folgen detail.canEdit.
const route = useRoute();
const detail = useTripDetailStore();
const tripId = String(route.params.id);
const options = ref<AccommodationOptionDto[]>([]);
const loadError = ref<string | null>(null);
const act = useAction();

const tripCurrency = computed(() => detail.trip?.currency ?? options.value[0]?.tripCurrency ?? 'EUR');
const canEdit = computed(() => detail.canEdit);
const money = (n: number | null | undefined) => (n == null ? '–' : formatMoney(n, tripCurrency.value));
const hasForeign = computed(() => options.value.some((o) => o.amount != null && o.currency !== tripCurrency.value));

async function load() {
  try {
    options.value = await api.listAccommodation(tripId);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}
onMounted(load);
useReloadOnSync(load);

function replace(updated: AccommodationOptionDto) {
  const i = options.value.findIndex((o) => o.id === updated.id);
  if (i >= 0) options.value[i] = updated;
  else options.value.push(updated);
}

// --- Vergleich: sortierbar, verworfene zuletzt, günstigster Gesamtpreis markiert ---
const sortKey = ref<SortKey>('priceTotal');
const sortDir = ref<SortDir>('asc');
const sorted = computed(() => sortOptions(options.value, sortKey.value, sortDir.value));
const cheapest = computed<AccommodationOptionDto | null>(() => {
  const priced = sorted.value.filter((o) => o.status !== 'DISCARDED' && o.priceTotalInTripCurrency != null);
  if (priced.length < 2) return null;
  return priced.reduce((min, o) => ((o.priceTotalInTripCurrency ?? 0) < (min.priceTotalInTripCurrency ?? 0) ? o : min));
});
const subline = computed(() => {
  const favorites = options.value.filter((o) => o.status === 'FAVORITE').length;
  const parts = [
    favorites ? `${favorites} ${favorites === 1 ? 'Favorit' : 'Favoriten'}` : null,
    cheapest.value ? `günstigster Gesamtpreis ${money(cheapest.value.priceTotalInTripCurrency)}` : null,
  ];
  return parts.filter(Boolean).join(' · ') || 'Noch keine Preise erfasst';
});

function cancellationLabel(o: AccommodationOptionDto): string {
  if (o.freeCancellationUntil) return `kostenlos bis ${formatDate(o.freeCancellationUntil, true)}`;
  if (o.cancellationTerms) return o.cancellationTerms;
  return '–';
}

// --- Details und Status einer Option ---
const openId = ref<string | null>(null);
const current = computed(() => options.value.find((o) => o.id === openId.value) ?? null);
const confirm = ref<{ option: AccommodationOptionDto; status: OptionStatus } | null>(null);
const confirmAct = useAction();
const deleting = ref<AccommodationOptionDto | null>(null);
const deleteAct = useAction();

const recorded = computed(() => {
  const o = current.value;
  if (!o || o.amount == null) return null;
  const rate = o.exchangeRate !== 1 && o.exchangeRate != null ? ` · Kurs 1 ${o.currency} = ${o.exchangeRate} ${o.tripCurrency}` : '';
  return `${formatMoney(o.amount, o.currency ?? undefined)} ${PRICE_UNIT_LABELS[o.priceUnit ?? 'TOTAL']}${rate}`;
});
const statusHint = computed(() => {
  switch (current.value?.status) {
    case 'BOOKED': return 'Zählt als Unterkunft der Reise – damit lässt sich die Reise auf „gebucht“ stellen.';
    case 'DISCARDED': return 'Bleibt zum Nachlesen stehen, steht im Vergleich aber zuletzt.';
    case 'FAVORITE': return 'Steht ganz vorne – reserviert oder gebucht ist damit noch nichts.';
    default: return 'Gesammelt zum Vergleichen.';
  }
});

function setStatus(o: AccommodationOptionDto, status: OptionStatus) {
  if (status === o.status) return;
  // Buchen und „nicht mehr gebucht“ betreffen die ganze Reise: mit Rückfrage.
  if (status === 'BOOKED' || o.status === 'BOOKED') {
    confirmAct.error.value = null;
    confirm.value = { option: o, status };
    return;
  }
  void act.run(async () => replace(await api.setAccommodationStatus(tripId, o.id, status)));
}
const confirmMessage = computed(() => {
  const c = confirm.value;
  if (!c) return '';
  return c.status === 'BOOKED'
    ? `„${c.option.name}“ gilt ab jetzt für alle Mitreisenden als gebuchte Unterkunft dieser Reise.`
    : `„${c.option.name}“ wird als nicht mehr gebucht vermerkt – etwa nach einer Stornierung. Die Reise behält ihren Status.`;
});
const confirmStatus = () => {
  const c = confirm.value;
  if (!c) return;
  void confirmAct.run(async () => {
    replace(await api.setAccommodationStatus(tripId, c.option.id, c.status));
    confirm.value = null;
  });
};
const doDelete = () => {
  const o = deleting.value;
  if (!o) return;
  void deleteAct.run(async () => {
    await api.removeAccommodation(tripId, o.id);
    options.value = options.value.filter((x) => x.id !== o.id);
    deleting.value = null;
    openId.value = null;
  });
};

// --- Formular: anlegen und ersetzen ---
interface OptionForm {
  name: string; placeName: string; latitude: number | null; longitude: number | null; link: string;
  amount: string; priceUnit: PriceUnit; nights: string; currency: string; exchangeRate: string;
  freeCancellationUntil: string; cancellationTerms: string; board: Board; notes: string;
}
const editing = ref<AccommodationOptionDto | 'new' | null>(null);
const formError = ref<string | null>(null);
const saving = ref(false);
const emptyForm = (): OptionForm => ({
  name: '', placeName: '', latitude: null, longitude: null, link: '', amount: '', priceUnit: 'TOTAL', nights: '',
  currency: tripCurrency.value, exchangeRate: '', freeCancellationUntil: '', cancellationTerms: '', board: 'NONE', notes: '',
});
const form = reactive<OptionForm>(emptyForm());
const isForeign = computed(() => form.currency.trim().toUpperCase() !== tripCurrency.value.toUpperCase());
const currencies = computed(() => {
  const own = tripCurrency.value.toUpperCase();
  return [own, ...COMMON_CURRENCIES.filter((c) => c !== own)];
});

function openForm(o?: AccommodationOptionDto) {
  Object.assign(form, emptyForm());
  if (o) {
    Object.assign(form, {
      name: o.name,
      placeName: o.placeName ?? '',
      latitude: o.latitude ?? null,
      longitude: o.longitude ?? null,
      link: o.link ?? '',
      amount: o.amount != null ? String(o.amount) : '',
      priceUnit: o.priceUnit ?? 'TOTAL',
      nights: o.nights != null ? String(o.nights) : '',
      currency: o.currency ?? tripCurrency.value,
      exchangeRate: o.exchangeRate != null && o.exchangeRate !== 1 ? String(o.exchangeRate) : '',
      freeCancellationUntil: o.freeCancellationUntil ?? '',
      cancellationTerms: o.cancellationTerms ?? '',
      board: o.board ?? 'NONE',
      notes: o.notes ?? '',
    } satisfies OptionForm);
  }
  formError.value = null;
  editing.value = o ?? 'new';
}
function editCurrent() {
  const o = current.value;
  if (!o) return;
  openId.value = null;
  openForm(o);
}
function onPick(p: Place | null) {
  form.latitude = p?.latitude ?? null;
  form.longitude = p?.longitude ?? null;
}

function toInput(): AccommodationOptionInput {
  const text = (v: string) => (v.trim() ? v.trim() : null);
  const nights = form.nights.trim() ? Number(form.nights) : null;
  if (nights != null && !Number.isInteger(nights)) throw new Error('Die Anzahl der Nächte muss eine ganze Zahl sein.');
  const base: AccommodationOptionInput = {
    name: form.name.trim(),
    placeName: text(form.placeName),
    latitude: form.latitude,
    longitude: form.longitude,
    link: text(form.link),
    nights,
    freeCancellationUntil: form.freeCancellationUntil || null,
    cancellationTerms: text(form.cancellationTerms),
    board: form.board,
    notes: text(form.notes),
  };
  if (!form.amount.trim()) return base;
  const amount = parseAmount(form.amount);
  if (amount == null) throw new Error('Preis als Betrag mit höchstens zwei Nachkommastellen eingeben, z. B. „1.250,00“.');
  const rate = form.exchangeRate.trim() ? parseRate(form.exchangeRate) : null;
  if (form.exchangeRate.trim() && rate == null) throw new Error('Kurs als Zahl eingeben, z. B. „0,085“.');
  return {
    ...base,
    amount,
    priceUnit: form.priceUnit,
    // Kurs nur bei Fremdwährung mitschicken: in Reiserwährung gilt immer 1
    currency: isForeign.value ? form.currency.trim().toUpperCase() : undefined,
    exchangeRate: isForeign.value ? (rate ?? undefined) : undefined,
  };
}

async function save() {
  formError.value = null;
  if (!form.name.trim()) {
    formError.value = 'Gib der Unterkunft einen Namen.';
    return;
  }
  saving.value = true;
  try {
    const input = toInput();
    checkedPrice({ ...input, exchangeRate: input.exchangeRate ?? null }, tripCurrency.value);
    const target = editing.value;
    const saved = target === 'new'
      ? await api.addAccommodation(tripId, input)
      : await api.updateAccommodation(tripId, (target as AccommodationOptionDto).id, input);
    replace(saved);
    editing.value = null;
  } catch (e) {
    formError.value = (e as Error).message;
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <div>
    <p v-if="loadError" class="error-text">{{ loadError }}</p>

    <div v-if="options.length" class="card mt-5 p-5">
      <p class="num text-[1.75rem] font-bold leading-none">
        {{ options.length }} <span class="text-[1.0625rem] font-normal text-muted">Optionen im Vergleich</span>
      </p>
      <p class="row-sub mt-2">{{ subline }}</p>
    </div>

    <div v-else-if="!loadError" class="card mt-5 p-5">
      <p class="text-[1.0625rem] font-semibold">Noch keine Unterkünfte im Blick</p>
      <p class="row-sub mt-1">
        Sammle ein paar Angebote an einem Ort und vergleiche Preise und Stornierfristen. Alle Mitreisenden sehen sie.
      </p>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Option hinzufügen</button>
    </div>

    <template v-if="options.length">
      <p class="section-label mt-5">Vergleich</p>
      <p class="row-sub">
        Alle Preise in {{ tripCurrency }}<template v-if="hasForeign">, Fremdwährungen mit dem erfassten Kurs umgerechnet</template>.
        Verworfene stehen zuletzt.
      </p>
      <div class="mt-3 flex items-center gap-2">
        <label class="flex min-h-[44px] min-w-0 flex-1 items-center justify-between gap-2 rounded-[var(--radius-card)] bg-surface px-4">
          <span class="shrink-0 text-muted">Sortiert nach</span>
          <select v-model="sortKey" class="min-w-0 bg-transparent text-accent outline-none">
            <option v-for="(label, key) in SORT_LABELS" :key="key" :value="key">{{ label }}</option>
          </select>
        </label>
        <button
          type="button"
          class="btn btn-tinted shrink-0 !px-3"
          :aria-label="sortDir === 'asc' ? 'Auf: aufsteigend sortiert – Reihenfolge umdrehen' : 'Ab: absteigend sortiert – Reihenfolge umdrehen'"
          @click="sortDir = sortDir === 'asc' ? 'desc' : 'asc'"
        >
          <svg aria-hidden="true" viewBox="0 0 12 12" class="mr-1 h-3 w-3 shrink-0 fill-current" :class="sortDir === 'asc' ? '' : 'rotate-180'">
            <path d="M6 1.2 10.2 6H7.6v4.8H4.4V6H1.8Z" />
          </svg>
          {{ sortDir === 'asc' ? 'Auf' : 'Ab' }}
        </button>
      </div>

      <div v-if="sorted.length" class="card mt-3">
        <table class="cmp">
          <caption class="sr-only">Unterkunfts-Optionen im Vergleich, Preise in {{ tripCurrency }}</caption>
          <thead>
            <tr>
              <th scope="col">Unterkunft</th>
              <th scope="col" class="text-right">Je Nacht</th>
              <th scope="col" class="text-right">Gesamt</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="o in sorted" :key="o.id" :class="o.status === 'DISCARDED' ? 'text-muted' : ''">
              <td>
                <button type="button" class="text-left font-semibold text-accent" :aria-label="`${o.name} anzeigen`" @click="openId = o.id">{{ o.name }}</button>
                <p v-if="o.placeName" class="row-sub">{{ o.placeName }}</p>
                <p class="mt-1 flex flex-wrap gap-1">
                  <span class="chip whitespace-nowrap" :class="statusChipClass(o.status)">{{ OPTION_STATUS_LABELS[o.status] }}</span>
                </p>
                <p v-if="o.freeCancellationUntil || o.cancellationTerms" class="row-sub mt-1">{{ cancellationLabel(o) }}</p>
              </td>
              <td class="num whitespace-nowrap text-right">{{ money(o.pricePerNightInTripCurrency) }}</td>
              <td class="num text-right">
                {{ money(o.priceTotalInTripCurrency) }}
                <p v-if="o.amount != null && (o.currency ?? o.tripCurrency) !== tripCurrency" class="row-sub">
                  erfasst {{ formatMoney(o.priceTotal ?? o.amount, o.currency ?? 'EUR') }}
                </p>
                <p v-if="cheapest && o.id === cheapest.id" class="mt-1">
                  <span class="chip chip-accent whitespace-nowrap">günstigster</span>
                </p>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <button v-if="canEdit" class="btn btn-primary btn-block mt-4" @click="openForm()">Option hinzufügen</button>
    </template>

    <p v-if="act.error.value" class="error-text">{{ act.error.value }}</p>

    <Sheet v-if="current" :title="current.name" @close="openId = null">
      <p v-if="current.placeName" class="mt-1 text-muted">{{ current.placeName }}</p>
      <dl class="mt-4 grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-[0.9375rem]">
        <dt class="text-muted">Je Nacht</dt>
        <dd class="num">{{ money(current.pricePerNightInTripCurrency) }}</dd>
        <dt class="text-muted">Gesamt</dt>
        <dd class="num">
          {{ money(current.priceTotalInTripCurrency) }}
          <span v-if="current.nights" class="text-muted">· {{ current.nights }} Nächte</span>
        </dd>
        <template v-if="recorded">
          <dt class="text-muted">Erfasst</dt>
          <dd class="num">{{ recorded }}</dd>
        </template>
        <dt class="text-muted">Stornierung</dt>
        <dd>{{ cancellationLabel(current) }}</dd>
        <dt class="text-muted">Verpflegung</dt>
        <dd>{{ BOARD_LABELS[current.board ?? 'NONE'] }}</dd>
        <template v-if="current.notes">
          <dt class="text-muted">Notizen</dt>
          <dd>{{ current.notes }}</dd>
        </template>
      </dl>
      <a
        v-if="current.link"
        :href="current.link"
        target="_blank"
        rel="noopener noreferrer"
        class="btn btn-tinted btn-block mt-4"
      >Zum Angebot öffnen <span aria-hidden="true">↗</span></a>

      <template v-if="canEdit">
        <p class="section-label mt-5">Status</p>
        <div class="grid grid-cols-2 gap-2" role="group" aria-label="Status der Option">
          <button
            v-for="s in OPTION_STATUSES"
            :key="s"
            type="button"
            class="btn btn-block"
            :class="s === current.status ? 'btn-primary' : 'btn-tinted'"
            :aria-pressed="s === current.status"
            @click="setStatus(current, s)"
          >{{ OPTION_STATUS_LABELS[s] }}</button>
        </div>
        <p class="row-sub mt-2">{{ statusHint }}</p>
        <div class="mt-5 grid gap-2">
          <button type="button" class="btn btn-tinted btn-block" @click="editCurrent">Bearbeiten</button>
          <button v-if="current.status !== 'BOOKED'" type="button" class="btn btn-danger btn-block" @click="deleting = current">Löschen</button>
          <p v-else class="row-sub">
            Gebucht und damit Teil der Reise. Zum Löschen zuerst den Status ändern, etwa auf „verworfen“ nach einer Stornierung.
          </p>
        </div>
      </template>
      <p v-else class="row-sub mt-4">OWNER und EDITOR ändern Optionen – du siehst sie nur.</p>
    </Sheet>

    <Sheet v-if="editing" :title="editing === 'new' ? 'Option hinzufügen' : 'Option bearbeiten'" @close="editing = null">
      <form class="mt-2 grid gap-3" novalidate @submit.prevent="save">
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Name</span>
          <input v-model="form.name" class="field" placeholder="z. B. Hotel Tivoria" autocomplete="off" />
        </label>
        <div>
          <span class="mb-1 block text-[0.8125rem] font-medium">Ort</span>
          <PlaceSearch
            input-id="option-place"
            v-model="form.placeName"
            label="Ort"
            located-title="Ort gefunden"
            :located="form.latitude != null"
            @pick="onPick"
          />
        </div>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Link zum Angebot</span>
          <input v-model="form.link" class="field" type="url" inputmode="url" placeholder="https://…" autocomplete="off" />
        </label>

        <p class="section-label !mb-0 mt-1">Preis</p>
        <div class="grid grid-cols-[1fr_auto] items-end gap-2">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Betrag</span>
            <input v-model="form.amount" class="field" inputmode="decimal" placeholder="1.250,00" autocomplete="off" />
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Für</span>
            <select v-model="form.priceUnit" class="field" aria-label="Preis gilt">
              <option value="TOTAL">gesamt</option>
              <option value="PER_NIGHT">je Nacht</option>
            </select>
          </label>
        </div>
        <div class="grid grid-cols-2 gap-2">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Nächte</span>
            <input v-model="form.nights" class="field" inputmode="numeric" placeholder="offen" autocomplete="off" />
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Währung</span>
            <select v-model="form.currency" class="field">
              <option v-for="c in currencies" :key="c" :value="c">{{ c }}</option>
            </select>
          </label>
        </div>
        <label v-if="isForeign" class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Kurs: 1 {{ form.currency }} in {{ tripCurrency }}</span>
          <input v-model="form.exchangeRate" class="field" inputmode="decimal" placeholder="z. B. 0,085" autocomplete="off" />
          <span class="row-sub mt-1 block">Kein automatischer Kurs – trag ein, was Anbieter oder Bank rechnen.</span>
        </label>

        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Kostenlos stornierbar bis</span>
          <input v-model="form.freeCancellationUntil" class="field" type="date" />
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Stornierbedingungen</span>
          <textarea v-model="form.cancellationTerms" class="field" rows="2" placeholder="z. B. 20 % Anzahlung, nicht erstattbar"></textarea>
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Verpflegung</span>
          <select v-model="form.board" class="field">
            <option v-for="(label, value) in BOARD_LABELS" :key="value" :value="value">{{ label }}</option>
          </select>
        </label>
        <label class="block">
          <span class="mb-1 block text-[0.8125rem] font-medium">Notizen</span>
          <textarea v-model="form.notes" class="field" rows="2" placeholder="z. B. Meerblick, 10 Minuten zum Strand"></textarea>
        </label>

        <p v-if="editing !== 'new' && editing.status === 'BOOKED'" class="row-sub">Diese Option ist gebucht – Änderungen sehen alle Mitreisenden.</p>
        <p v-if="formError" class="error-text !mx-0">{{ formError }}</p>
        <button class="btn btn-primary btn-block" type="submit" :disabled="saving">
          {{ editing === 'new' ? 'Hinzufügen' : 'Änderungen sichern' }}
        </button>
      </form>
    </Sheet>

    <ConfirmSheet
      v-if="confirm"
      :title="confirm.status === 'BOOKED' ? 'Unterkunft buchen?' : 'Buchung aufheben?'"
      :variant="confirm.status === 'BOOKED' ? 'primary' : 'danger'"
      :message="confirmMessage"
      :confirm-label="OPTION_STATUS_LABELS[confirm.status]"
      :pending="confirmAct.pending.value"
      :error="confirmAct.error.value"
      @confirm="confirmStatus"
      @close="confirm = null; confirmAct.error.value = null"
    />
    <ConfirmSheet
      v-if="deleting"
      title="Option löschen?"
      :message="`„${deleting.name}“ wird für alle Mitreisenden entfernt.`"
      confirm-label="Löschen"
      :pending="deleteAct.pending.value"
      :error="deleteAct.error.value"
      @confirm="doDelete"
      @close="deleting = null"
    />
  </div>
</template>
