<script setup lang="ts">
// Mögliche Zeiträume einer Idee oder reservierten Reise (#17, #18) mit den Urlaubstagen, die jeder kostet (#33).
import { computed, onMounted, reactive, ref } from 'vue';
import { api, type TripDto, type TripLeaveCostDto, type TripPeriodDto } from '../api/client';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { formatRange, parseIsoDate } from '../lib/format';
import { periodLeaveLabel } from '../lib/leave';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import ConfirmSheet from './ConfirmSheet.vue';
import DateRangeField from './DateRangeField.vue';
import ReservePeriodSheet from './ReservePeriodSheet.vue';

const props = defineProps<{ tripId: string }>();
const { tripId } = props;
const detail = useTripDetailStore();
const list = useTripsStore();

// Mögliche Zeiträume (#17): sammeln, bevorzugen, entfernen – bei Ideen und reservierten Reisen
const periodAction = useAction();
const periodForm = reactive({ start: '', end: '' });
/** Das Formular für einen neuen Zeitraum erscheint erst auf Klick. */
const periodFormOpen = ref(false);
const periods = computed(() => detail.trip?.periods ?? []);
// Reservieren (#18): bei einer Idee wählen, bei einer reservierten Reise verschiebt der Stern die Reservierung
const reserved = computed(() => detail.trip?.status === 'RESERVED');
const reserving = ref(false);
const movingTo = ref<TripPeriodDto | null>(null);
// Urlaubstage je Zeitraum (#33): was jeder Zeitraum an Urlaub kostet – mit den eigenen Einstellungen gerechnet.
const leaveCost = ref<TripLeaveCostDto | null>(null);
const leaveCostOf = (p: TripPeriodDto) => leaveCost.value?.periods.find((c) => c.periodId === p.id);
/** „4 Urlaubstage“ oder „4 Urlaubstage · sparsamster“ – leer, solange keine Kosten vorliegen. */
function periodLeaveText(p: TripPeriodDto): string {
  const cost = leaveCostOf(p);
  if (!cost) return '';
  return periodLeaveLabel(cost);
}

function periodLength(p: TripPeriodDto): string {
  const days = Math.round((parseIsoDate(p.endDate).getTime() - parseIsoDate(p.startDate).getTime()) / 864e5) + 1;
  return `${days} ${days === 1 ? 'Tag' : 'Tage'}`;
}
/** Aktion ausführen, Reise im Detail übernehmen und die Liste (Kalender, Trips) neu laden. */
async function changePeriod(request: () => Promise<TripDto | void>) {
  const result = await periodAction.run(request);
  if (result) detail.trip = result;
  if (result !== undefined) list.load();
  if (result !== undefined) void loadLeaveCost(); // die Zeiträume haben sich geändert
}
async function loadLeaveCost() {
  leaveCost.value = await api.tripLeaveCost(tripId).catch(() => null); // ohne Urlaubstage bleibt die Seite nutzbar
}
async function addPeriod() {
  // Erster Zeitraum ohne bevorzugten: gleich zum bevorzugten machen, damit die Idee einen Zeitraum hat
  const preferred = !periods.value.some((p) => p.preferred);
  await changePeriod(() => api.addPeriod(tripId, { startDate: periodForm.start, endDate: periodForm.end, preferred }));
  if (!periodAction.error.value) { Object.assign(periodForm, { start: '', end: '' }); periodFormOpen.value = false; }
}
function preferPeriod(p: TripPeriodDto) {
  return changePeriod(() => api.setPeriodPreferred(tripId, p.id, true));
}
function removePeriod(p: TripPeriodDto) {
  return changePeriod(() => api.removePeriod(tripId, p.id));
}
function starPeriod(p: TripPeriodDto) {
  // bei einer reservierten Reise gilt der neue Zeitraum sofort für alle: erst nachfragen
  if (reserved.value) {
    movingTo.value = p;
    return;
  }
  return preferPeriod(p);
}
async function moveReservation() {
  const p = movingTo.value;
  movingTo.value = null;
  if (p) await preferPeriod(p);
}

onMounted(loadLeaveCost);
useReloadOnSync(loadLeaveCost);
</script>

<template>
  <section>
    <!-- Mögliche Zeiträume (#17): bei Ideen und reservierten Reisen -->
    <template v-if="detail.trip">
      <p class="section-label">Mögliche Zeiträume</p>
      <div v-if="periods.length" class="group">
        <div v-for="p in periods" :key="p.id" class="row gap-2">
          <button
            v-if="detail.canEdit"
            class="btn btn-plain !min-h-[44px] !px-1.5"
            :aria-pressed="p.preferred"
            :aria-label="`${formatRange(p.startDate, p.endDate)} ${reserved ? 'reservieren' : 'bevorzugen'}`"
            :disabled="periodAction.pending.value || p.preferred"
            @click="starPeriod(p)"
          >
            <span class="text-[1.25rem] leading-none" aria-hidden="true">{{ p.preferred ? '★' : '☆' }}</span>
          </button>
          <div class="min-w-0 flex-1">
            <p class="num">{{ formatRange(p.startDate, p.endDate) }}</p>
            <p class="row-sub">
              {{ p.preferred ? `${reserved ? 'Reservierter' : 'Bevorzugter'} Zeitraum · ${periodLength(p)}` : periodLength(p) }}
              <!-- Urlaubstage je Zeitraum (#33): gerechnet mit den eigenen Einstellungen, der sparsamste ist markiert -->
              <template v-if="periodLeaveText(p)"> · {{ periodLeaveText(p) }}</template>
            </p>
          </div>
          <button
            v-if="detail.canEdit && !(p.preferred && reserved)"
            class="btn btn-plain !min-h-[44px] shrink-0 !px-1.5 text-danger"
            :aria-label="`${formatRange(p.startDate, p.endDate)} entfernen`"
            :disabled="periodAction.pending.value"
            @click="removePeriod(p)"
          >
            <span class="text-[1.125rem] leading-none" aria-hidden="true">✕</span>
          </button>
        </div>
      </div>
      <p v-else class="row-sub px-4">{{ detail.canEdit ? 'Noch kein Zeitraum – sammle unten ein paar Möglichkeiten.' : 'Noch kein Zeitraum.' }}</p>
      <p v-if="periodAction.error.value" class="error-text">{{ periodAction.error.value }}</p>

      <div v-if="detail.canEdit && detail.trip.status === 'IDEA' && periods.length" class="p-3">
        <button class="btn btn-primary btn-block" :disabled="periodAction.pending.value" @click="reserving = true">
          Zeitraum reservieren
        </button>
      </div>

      <div v-if="detail.canEdit && !periodFormOpen" class="p-3">
        <button class="btn btn-block" :class="periods.length ? 'btn-tinted' : 'btn-primary'" aria-controls="new-period" :aria-expanded="periodFormOpen" @click="periodFormOpen = true">Zeitraum hinzufügen</button>
      </div>
      <form v-if="detail.canEdit && periodFormOpen" id="new-period" class="group mt-3" @submit.prevent="addPeriod">
        <p class="section-label">Neuer Zeitraum</p>
        <div class="row gap-3"><span class="shrink-0">Zeitraum</span>
          <DateRangeField v-model:start="periodForm.start" v-model:end="periodForm.end" title="Neuer Zeitraum" />
        </div>
        <div class="p-3 grid gap-2">
          <button type="submit" class="btn btn-tinted btn-block" :disabled="periodAction.pending.value || !periodForm.start || !periodForm.end">Zeitraum speichern</button>
          <button type="button" class="btn btn-plain btn-block" @click="periodFormOpen = false">Abbrechen</button>
        </div>
      </form>
      <p v-if="detail.canEdit" class="row-sub mt-2 px-4">
        <template v-if="reserved">
          Der Stern verschiebt die Reservierung auf diesen Zeitraum – er gilt dann bei allen Teilnehmern als belegt.
          Alternativen lassen sich entfernen, der reservierte Zeitraum nicht.
        </template>
        <template v-else>
          Der Stern macht einen Zeitraum zum bevorzugten – er steht dann auf der Reise. Beim Reservieren bleibt er, die anderen bleiben als Alternativen.
        </template>
      </p>
    </template>
    <!-- Zeitraum reservieren (#18); Rückfrage, bevor die Reservierung auf einen anderen Zeitraum wandert -->
    <ReservePeriodSheet v-if="reserving" :trip-id="tripId" @close="reserving = false" />
    <ConfirmSheet
      v-if="movingTo"
      title="Reservierung verschieben?"
      variant="primary"
      :message="`Der Zeitraum ${formatRange(movingTo.startDate, movingTo.endDate)} gilt ab sofort bei allen Teilnehmern als belegt. Der bisher reservierte Zeitraum wird wieder frei.`"
      confirm-label="Reservierung verschieben"
      :pending="periodAction.pending.value"
      :error="periodAction.error.value"
      @confirm="moveReservation"
      @close="movingTo = null; periodAction.error.value = null"
    />
  </section>
</template>
