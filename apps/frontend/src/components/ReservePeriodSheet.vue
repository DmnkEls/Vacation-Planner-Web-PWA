<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { api, type ActivityDto, type TripPeriodDto } from '../api/client';
import { formatRange, parseIsoDate } from '../lib/format';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import PeriodWarning from './PeriodWarning.vue';
import Sheet from './Sheet.vue';

/** Zeitraum reservieren (#18): Wahl aus den gesammelten Zeiträumen – oder direkt einen angeben. */
const props = defineProps<{ tripId: string }>();
const emit = defineEmits<{ (e: 'close'): void }>();
const detail = useTripDetailStore();
const list = useTripsStore();
const reserve = useAction();

const periods = computed(() => detail.trip?.periods ?? []);
/** Zurück von „festgelegt“: die Reise hat ihren Zeitraum schon, es gibt nichts zu wählen. */
const keepsPeriod = computed(
  () => periods.value.length === 0 && !!detail.trip?.startDate && detail.trip?.status !== 'IDEA',
);
const needsDates = computed(() => periods.value.length === 0 && !keepsPeriod.value);
const selected = ref<string>(periods.value.find((p) => p.preferred)?.id ?? periods.value[0]?.id ?? '');
const dates = reactive({ start: detail.trip?.startDate ?? '', end: detail.trip?.endDate ?? '' });

// Aktivitäten der Reise für den Hinweis auf Einträge, die durch den gewählten Zeitraum aus dem Reisezeitraum
// fallen (Review zu PR #49, Punkt 3). Scheitert das Lesen, fehlt nur der Hinweis.
const activities = ref<ActivityDto[]>([]);
onMounted(async () => {
  try {
    activities.value = await api.listActivities(props.tripId);
  } catch {
    activities.value = [];
  }
});
const chosen = computed(() => periods.value.find((p) => p.id === selected.value));
/** Der Zeitraum, der durch die Reservierung gilt: der gewählte Vorschlag oder die direkt eingetippten Daten. */
const next = computed(() =>
  !needsDates.value && chosen.value
    ? { start: chosen.value.startDate, end: chosen.value.endDate }
    : { start: dates.start, end: dates.end },
);

function periodLength(p: TripPeriodDto): string {
  const days = Math.round((parseIsoDate(p.endDate).getTime() - parseIsoDate(p.startDate).getTime()) / 864e5) + 1;
  return `${days} ${days === 1 ? 'Tag' : 'Tage'}`;
}

async function submit() {
  const updated = await reserve.run(async () => {
    if (needsDates.value) {
      // noch nichts gesammelt: Zeitraum anlegen (bevorzugt) und sofort reservieren
      await api.addPeriod(props.tripId, { startDate: dates.start, endDate: dates.end, preferred: true });
      return api.changeTripStatus(props.tripId, 'RESERVED');
    }
    return api.changeTripStatus(props.tripId, 'RESERVED', selected.value || undefined);
  });
  if (updated) {
    detail.trip = updated;
    list.load();
    emit('close');
  }
}
</script>

<template>
  <Sheet title="Zeitraum reservieren" @close="emit('close')">
    <p class="row-sub mt-2 px-1">
      Der reservierte Zeitraum gilt bei allen Teilnehmern im Kalender als belegt. Ab jetzt lassen sich Mitreisende einladen –
      aufheben geht jederzeit.
    </p>
    <form @submit.prevent="submit">
      <p v-if="keepsPeriod" class="row-sub mt-3 px-1">
        Die Reise behält ihren Zeitraum {{ formatRange(dates.start, dates.end) }}.
      </p>
      <div v-else-if="!needsDates" class="group mt-3" role="radiogroup" aria-label="Zeitraum für die Reservierung">
        <label v-for="p in periods" :key="p.id" class="row gap-3">
          <input v-model="selected" type="radio" name="reserve-period" :value="p.id" class="radio" />
          <span class="min-w-0 flex-1">
            <span class="num block">{{ formatRange(p.startDate, p.endDate) }}</span>
            <span class="row-sub">{{ p.preferred ? `Bevorzugter Zeitraum · ${periodLength(p)}` : periodLength(p) }}</span>
          </span>
        </label>
      </div>
      <div v-else class="group mt-3">
        <p class="section-label !px-4 !pt-3">Noch kein Zeitraum gesammelt</p>
        <label class="row"><span class="flex-1">Von</span>
          <input v-model="dates.start" type="date" aria-label="Reservieren von" class="num bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
        </label>
        <label class="row"><span class="flex-1">Bis</span>
          <input v-model="dates.end" type="date" :min="dates.start" aria-label="Reservieren bis" class="num bg-transparent text-right text-[1.0625rem] text-accent outline-none" />
        </label>
      </div>
      <PeriodWarning
        v-if="!keepsPeriod"
        :activities="activities"
        :current-start="detail.trip?.startDate"
        :current-end="detail.trip?.endDate"
        :next-start="next.start"
        :next-end="next.end"
      />
      <p v-if="reserve.error.value" class="error-text !mx-0">{{ reserve.error.value }}</p>
      <button
        type="submit"
        class="btn btn-primary btn-block mt-4"
        :disabled="reserve.pending.value || (needsDates && (!dates.start || !dates.end || dates.end < dates.start))"
      >Zeitraum reservieren</button>
    </form>
  </Sheet>
</template>
