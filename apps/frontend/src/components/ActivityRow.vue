<script setup lang="ts">
// Eine Aktivität als Zeile: Uhrzeit, Titel und Status. `dated` nennt statt der Uhrzeit den Tag (außerhalb der Reisetage).
import { computed } from 'vue';
import type { ActivityDto } from '../api/client';
import { bookedLabel, dayLabel, planLine, timeLabel } from '../lib/activities';

const props = defineProps<{ activity: ActivityDto; dated?: boolean }>();
const status = computed(() => bookedLabel(props.activity));
</script>

<template>
  <button type="button" class="row min-w-0 flex-1 text-left active:bg-fill">
    <span v-if="!dated && activity.startTime" class="num w-[3.25rem] shrink-0 font-semibold text-accent">{{ timeLabel(activity.startTime) }}</span>
    <!-- Reicht die Breite nicht für Titel und Status nebeneinander, rutscht der Status darunter -->
    <span class="flex min-w-0 flex-1 flex-wrap items-center justify-between gap-x-3 gap-y-1">
      <span class="min-w-0 flex-[1_1_9rem]">
        <span class="block break-words">{{ activity.title }}</span>
        <span class="row-sub block break-words">{{ dated ? `${dayLabel(activity.date, true)} · ` : '' }}{{ planLine(activity) }}</span>
      </span>
      <span v-if="status" class="chip chip-booked shrink-0">{{ status }}</span>
    </span>
  </button>
</template>
