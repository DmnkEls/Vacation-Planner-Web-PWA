<script setup lang="ts">
import { computed } from 'vue';
import type { ActivityDto } from '../api/client';
import { leavingDaysLabel, leavingPeriod } from '../lib/activities';

/**
 * Hinweis im Formular für die Reisedaten (#23, Review-Punkt 3): Aktivitäten, die durch den neuen Zeitraum aus
 * dem Reisezeitraum fallen, bleiben gespeichert, fehlten aber im Tagesplan. Der Zeitraum der Reise kann sich
 * später ändern – diese Warnung gehört neben die Datumsfelder. Ohne Änderung des Zeitraums oder ohne
 * betroffene Einträge rendert die Komponente nichts.
 */
const props = defineProps<{
  activities: ActivityDto[];
  /** Heutiger Zeitraum der Reise. */
  currentStart?: string | null;
  currentEnd?: string | null;
  /** Eingetippter Zeitraum; fehlt ein Datum, gibt es danach keine Reisetage. */
  nextStart?: string | null;
  nextEnd?: string | null;
}>();

const leaving = computed(() =>
  leavingPeriod(props.activities, props.currentStart, props.currentEnd, props.nextStart, props.nextEnd),
);
const count = computed(() => leaving.value.length);
const days = computed(() => leavingDaysLabel(leaving.value));
</script>

<template>
  <p v-if="count" role="status" class="mt-2 rounded-xl bg-fill px-4 py-2.5 text-[0.875rem]">
    {{ count }} {{ count === 1 ? 'Aktivität liegt' : 'Aktivitäten liegen' }} nach der Änderung außerhalb des Reisezeitraums ({{ days }})
    – {{ count === 1 ? 'sie bleibt' : 'sie bleiben' }} gespeichert, {{ count === 1 ? 'fehlt' : 'fehlen' }} aber im Tagesplan.
  </p>
</template>
