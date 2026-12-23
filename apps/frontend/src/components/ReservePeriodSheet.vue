<script setup lang="ts">
import DateRangeField from './DateRangeField.vue';
import { computed, onMounted, reactive, ref } from 'vue';
import { api, type ActivityDto, type TripPeriodDto } from '../api/client';
import { formatRange, parseIsoDate } from '../lib/format';
import { useTripDetailStore } from '../stores/tripDetail';
import { useTripsStore } from '../stores/trips';
import { useAction } from '../lib/useAction';
import PeriodWarning from './PeriodWarning.vue';
import Sheet from './Sheet.vue';
import FormBody from './FormBody.vue';
import FormField from './FormField.vue';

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
  <Sheet form title="Zeitraum reservieren" @close="emit('close')">
    <FormBody
      submit-label="Zeitraum reservieren" :error="reserve.error.value" :pending="reserve.pending.value"
      :disabled="needsDates && (!dates.start || !dates.end || dates.end < dates.start)" @submit="submit"
    >
      <p class="row-sub px-1">
        Der reservierte Zeitraum gilt bei allen Teilnehmern im Kalender als belegt. Ab jetzt lassen sich Mitreisende einladen –
        aufheben geht jederzeit.
      </p>
      <p v-if="keepsPeriod" class="row-sub px-1">
        Die Reise behält ihren Zeitraum {{ formatRange(dates.start, dates.end) }}.
      </p>
      <div v-else-if="!needsDates" class="group" role="radiogroup" aria-label="Zeitraum für die Reservierung">
        <label v-for="p in periods" :key="p.id" class="row gap-3">
          <input v-model="selected" type="radio" name="reserve-period" :value="p.id" class="radio" />
          <span class="min-w-0 flex-1">
            <span class="num block">{{ formatRange(p.startDate, p.endDate) }}</span>
            <span class="row-sub">{{ p.preferred ? `Bevorzugter Zeitraum · ${periodLength(p)}` : periodLength(p) }}</span>
          </span>
        </label>
      </div>
      <FormField v-else v-slot="{ attrs }" name="period" label="Zeitraum" hint="Für diese Reise ist noch kein Zeitraum gesammelt.">
        <DateRangeField v-bind="attrs" v-model:start="dates.start" v-model:end="dates.end" title="Zeitraum reservieren" variant="field" />
      </FormField>
      <PeriodWarning
        v-if="!keepsPeriod"
        :activities="activities"
        :current-start="detail.trip?.startDate"
        :current-end="detail.trip?.endDate"
        :next-start="next.start"
        :next-end="next.end"
      />
    </FormBody>
  </Sheet>
</template>
