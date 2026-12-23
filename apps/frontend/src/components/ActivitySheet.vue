<script setup lang="ts">
// Eine Aktivität im Detail: Ort, Kosten, Stopps und Notizen. Hier stehen auch Bearbeiten, Verschieben und Löschen.
import { computed, nextTick, ref } from 'vue';
import type { ActivityDto } from '../api/client';
import { CATEGORY_LABELS, bookedLabel, costLabel, dayLabel, timeLabel } from '../lib/activities';
import { googleMapsPlaceUrl } from '../lib/maps';
import RowChevron from './RowChevron.vue';
import Sheet from './Sheet.vue';

/** `rank` zählt ab 0 unter den Ideen des Tages; -1, wenn der Eintrag nicht verschoben werden kann. */
const props = defineProps<{ activity: ActivityDto; canEdit: boolean; rank: number; ideas: number }>();
const emit = defineEmits<{ close: []; edit: []; remove: []; move: [to: number] }>();

const when = computed(() => {
  const day = dayLabel(props.activity.date, true);
  return props.activity.startTime ? `${day}, ${timeLabel(props.activity.startTime)}\u00a0Uhr` : `Idee für ${day}`;
});
const facts = computed(() => [CATEGORY_LABELS[props.activity.category], costLabel(props.activity)].filter(Boolean).join(' · '));
const mapUrl = computed(() => {
  const a = props.activity;
  return a.latitude != null && a.longitude != null ? googleMapsPlaceUrl(a.placeName || a.title, a.latitude, a.longitude) : null;
});
const place = computed(() => props.activity.placeName || (mapUrl.value ? props.activity.title : ''));
const site = computed(() => { try { return new URL(props.activity.link ?? '').hostname.replace(/^www\./, ''); } catch { return ''; } });
const stops = computed(() => props.activity.tour?.stops ?? []);
const timed = computed(() => stops.value.some((s) => s.time));

const buttons = ref<HTMLElement | null>(null);
/** Am Rand der Liste sperrt sich der Knopf; der Fokus geht dann zum anderen, statt verloren zu gehen. */
async function move(delta: -1 | 1) {
  emit('move', props.rank + delta);
  await nextTick();
  if (props.rank === (delta < 0 ? 0 : props.ideas - 1)) buttons.value?.querySelector<HTMLElement>('button:not([disabled])')?.focus();
}
</script>

<template>
  <Sheet :title="activity.title" view @close="emit('close')">
    <div class="card p-4">
      <div class="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
        <p class="num font-semibold">{{ when }}</p>
        <span v-if="bookedLabel(activity)" class="chip chip-booked">{{ bookedLabel(activity) }}</span>
      </div>
      <p class="num mt-1 text-[0.9375rem] text-muted">{{ facts }}</p>
    </div>

    <ul v-if="place || site" class="group mt-3">
      <li v-if="place">
        <a v-if="mapUrl" class="row active:bg-fill" :href="mapUrl" target="_blank" rel="noopener noreferrer">
          <span class="min-w-0 flex-1"><span class="block break-words">{{ place }}</span><span class="row-sub block">In Google Maps öffnen</span></span>
          <RowChevron />
        </a>
        <p v-else class="row break-words">{{ place }}</p>
      </li>
      <li v-if="site">
        <a class="row active:bg-fill" :href="activity.link!" target="_blank" rel="noopener noreferrer">
          <span class="min-w-0 flex-1"><span class="block break-words">{{ site }}</span><span class="row-sub block">Link öffnen</span></span>
          <RowChevron />
        </a>
      </li>
    </ul>

    <template v-if="stops.length || activity.tour?.endPlaceName">
      <h3 class="section-label">Stopps</h3>
      <ol class="group">
        <li v-for="(s, i) in stops" :key="i" class="row">
          <span v-if="timed" class="num w-[3.25rem] shrink-0 font-semibold text-accent">{{ timeLabel(s.time) }}</span>
          <span class="min-w-0 flex-1"><span class="block break-words">{{ s.name }}</span><span v-if="s.note" class="row-sub block break-words">{{ s.note }}</span></span>
        </li>
        <li v-if="activity.tour?.endPlaceName" class="row"><span class="min-w-0 flex-1 break-words">Ende: {{ activity.tour.endPlaceName }}</span></li>
      </ol>
    </template>

    <template v-if="activity.notes">
      <h3 class="section-label">Notizen</h3>
      <p class="card whitespace-pre-line break-words p-4">{{ activity.notes }}</p>
    </template>

    <template v-if="canEdit && rank >= 0 && ideas > 1">
      <h3 class="section-label">Reihenfolge</h3>
      <div class="card p-4">
        <p role="status" class="text-[0.9375rem] text-muted">Platz {{ rank + 1 }} von {{ ideas }} unter den Ideen</p>
        <div ref="buttons" class="mt-3 grid grid-cols-2 gap-2 max-[359px]:grid-cols-1">
          <button type="button" class="btn btn-tinted" :disabled="rank === 0" @click="move(-1)">Nach oben</button>
          <button type="button" class="btn btn-tinted" :disabled="rank === ideas - 1" @click="move(1)">Nach unten</button>
        </div>
      </div>
    </template>

    <div v-if="canEdit" class="mt-5 grid gap-2">
      <button type="button" class="btn btn-tinted btn-block" @click="emit('edit')">Bearbeiten</button>
      <button type="button" class="btn btn-danger btn-block" @click="emit('remove')">Aktivität löschen</button>
    </div>
  </Sheet>
</template>
