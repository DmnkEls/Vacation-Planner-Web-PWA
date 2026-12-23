<script setup lang="ts">
// Transfer zwischen Ankunftsort und Unterkunft: Direktfahrten aus dem Fahrplan (#17), dazu Taxi und der Weg mit Umstieg
// als Schätzung (#212). Ohne Fahrplan bleiben nur die Schätzungen. Preise gibt es nicht, weil keine Quelle sie nennt.
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { api, type DirectRidesDto, type TransferOptionDto } from '../api/client';
import { formatDate, todayIso } from '../lib/format';
import { comparedText, defaultMoment, minutesBetween, momentFor, rideLabel, shiftLocal, spanLabel } from '../lib/transfers';

const props = defineProps<{
  fromLat: number; fromLon: number; toLat: number; toLon: number; toName: string;
  /** Ankunft bzw. mit `arriveBy` Abfahrt der Strecke, in Ortszeit */
  at: string;
  arriveBy?: boolean;
  flight?: boolean;
}>();
const options = ref<TransferOptionDto[]>([]);
const failed = ref(false);
const direct = ref<DirectRidesDto | null>(null);
const searching = ref(false);
const moment = ref('');
const editing = ref(false);
const timeInput = ref('');
const timeField = ref<HTMLInputElement | null>(null);
let search = 0;

const LABELS: Record<TransferOptionDto['mode'], string> = { WALK: 'Zu Fuß', TAXI: 'Taxi', TRANSIT: 'Bus oder Bahn' };

/** Es gibt einen Fahrplan für diesen Weg, auch wenn gerade nichts fährt. */
const scheduled = computed(() => direct.value?.status === 'OK' || direct.value?.status === 'NONE_IN_WINDOW');
const rides = computed(() => direct.value?.rides ?? []);
const compared = computed(() => (direct.value ? comparedText(direct.value) : null));
const momentTitle = computed(() =>
  props.arriveBy ? (props.flight ? 'Am Flughafen sein bis' : 'Am Abfahrtsort sein bis') : (props.flight ? 'Fertig am Ausgang' : 'Bereit zur Weiterfahrt'));
const momentNote = computed(() => {
  const minutes = Math.abs(minutesBetween(props.at, moment.value));
  if (props.arriveBy) return `${spanLabel(minutes)} vor ${props.flight ? 'dem Abflug' : 'der Abfahrt'}`;
  return `${spanLabel(minutes)} nach der ${props.flight ? 'Landung' : 'Ankunft'}`;
});

const clock = (at: string) => at.slice(11, 16);
/** Haltestellen nur nennen, wo sie neu sind: bei der ersten Fahrt und wenn eine andere woanders hält. */
const showStops = (i: number) => i === 0 || rides.value[i].boardStop !== rides.value[0].boardStop || rides.value[i].alightStop !== rides.value[0].alightStop;

async function loadOptions() {
  failed.value = false;
  try {
    options.value = await api.transferOptions(props.fromLat, props.fromLon, props.toLat, props.toLon);
  } catch {
    failed.value = true;
  }
}

async function loadDirect() {
  const mine = ++search;
  if (props.at.slice(0, 10) < todayIso()) { // vorbei: kein Fahrplan mehr nötig
    direct.value = null;
    searching.value = false;
    return;
  }
  searching.value = true;
  let found: DirectRidesDto | null = null;
  try {
    found = await api.directRides({ lat: props.fromLat, lon: props.fromLon }, { lat: props.toLat, lon: props.toLon }, moment.value, !!props.arriveBy, !!props.flight);
  } catch {
    /* offline oder Dienst weg: Die Schätzungen genügen */
  }
  if (mine !== search) return;
  direct.value = found;
  searching.value = false;
}

function start() {
  moment.value = defaultMoment(props.at, !!props.arriveBy, !!props.flight);
  editing.value = false;
  direct.value = null;
  void loadOptions();
  void loadDirect();
}

function edit() {
  timeInput.value = clock(moment.value);
  editing.value = true;
  void nextTick(() => timeField.value?.focus());
}

function applyTime() {
  editing.value = false;
  if (!timeInput.value) return;
  const next = momentFor(props.at, timeInput.value, !!props.arriveBy);
  if (next === moment.value) return;
  moment.value = next;
  void loadDirect();
}

onMounted(start);
watch(() => [props.fromLat, props.fromLon, props.toLat, props.toLon, props.at, props.arriveBy, props.flight], start);
</script>

<template>
  <div>
    <ul v-if="scheduled || searching || !failed" class="group">
      <li v-if="scheduled" class="px-4 py-2.5">
        <form v-if="editing" class="flex items-end justify-between gap-3" @submit.prevent="applyTime">
          <label class="min-w-0">
            <span class="block">{{ momentTitle }}</span>
            <input ref="timeField" v-model="timeInput" type="time" required class="input mt-1" />
          </label>
          <button type="submit" class="inline-flex min-h-[44px] shrink-0 items-center text-accent underline">Übernehmen</button>
        </form>
        <div v-else class="flex items-center justify-between gap-3">
          <p class="min-w-0">{{ momentTitle }}<span class="row-sub block">{{ momentNote }}</span></p>
          <button type="button" class="num inline-flex min-h-[44px] shrink-0 items-center text-accent underline" @click="edit">{{ clock(moment) }} ändern</button>
        </div>
      </li>
      <li v-if="searching" class="px-4 py-3" role="status"><p class="row-sub">Direktfahrten werden gesucht …</p></li>
      <template v-else-if="scheduled">
        <li v-if="compared" class="px-4 py-3">
          <p><span class="chip chip-reserved">{{ compared.title }}</span></p>
          <p class="row-sub mt-1">{{ compared.note }}</p>
        </li>
        <li v-if="!rides.length" class="px-4 py-3">
          <p><span class="chip chip-reserved">Keine Direktfahrt zwischen {{ clock(direct!.windowStart) }} und {{ clock(direct!.windowEnd) }} gefunden</span></p>
        </li>
        <li v-for="(r, i) in rides" :key="`${r.boardStop}${r.boardAt}${r.line}`" class="px-4 py-3" data-testid="direct-ride">
          <p v-if="arriveBy && i === 0" class="mb-1"><span class="chip chip-accent">Spätestens so</span></p>
          <div class="flex items-baseline justify-between gap-3">
            <p class="num font-medium">{{ clock(r.leaveAt) }} – {{ clock(r.arriveAt) }}</p>
            <p class="row-sub num shrink-0">{{ spanLabel(minutesBetween(r.leaveAt, r.arriveAt)) }}</p>
          </div>
          <p class="break-words">{{ rideLabel(r) }}</p>
          <template v-if="showStops(i)">
            <p v-if="arriveBy" class="row-sub">{{ r.walkMinutes }} Min. zu Fuß bis {{ r.boardStop }}, Abfahrt um {{ clock(r.boardAt) }}</p>
            <template v-else>
              <p class="row-sub">Einsteigen: {{ r.boardStop }}</p>
              <p class="row-sub">Aussteigen: {{ r.alightStop }} um {{ clock(r.alightAt) }}, dann {{ r.walkMinutes }} Min. zu Fuß</p>
            </template>
          </template>
          <p v-if="arriveBy && i === 1" class="row-sub">Eine Fahrt früher als Reserve</p>
        </li>
      </template>
      <li v-for="o in options" :key="o.mode" class="px-4 py-3">
        <template v-if="scheduled && o.mode === 'TRANSIT'">
          <p>Mit Umstieg</p>
          <a :href="o.mapsUrl" target="_blank" rel="noopener noreferrer" class="inline-flex min-h-[44px] items-center text-accent underline">In Google Maps suchen</a>
        </template>
        <template v-else>
          <p class="font-medium">{{ LABELS[o.mode] }} · ca. {{ spanLabel(o.minutes) }}{{ scheduled ? '' : ` nach ${toName}` }}</p>
          <p v-if="scheduled && arriveBy" class="row-sub num mt-0.5">{{ o.mode === 'WALK' ? 'Losgehen' : 'Losfahren' }} um {{ clock(shiftLocal(moment, -o.minutes)) }}</p>
          <p v-else-if="direct?.status === 'NO_LINE' && o.mode === 'TRANSIT'" class="row-sub mt-0.5">Keine direkte Fahrt gefunden. Die Zeit ist grob geschätzt.</p>
          <p v-else-if="!scheduled" class="row-sub mt-0.5">{{ o.note }}</p>
          <a :href="o.mapsUrl" target="_blank" rel="noopener noreferrer" class="mt-1 inline-flex min-h-[44px] items-center text-accent underline">{{ direct?.status === 'NO_LINE' && o.mode === 'TRANSIT' ? 'In Google Maps suchen' : 'Route planen' }}</a>
        </template>
      </li>
    </ul>
    <p v-if="failed" class="row-sub mt-1">Schätzungen gerade nicht verfügbar.</p>
    <p v-if="scheduled && !searching" class="row-sub mt-1.5">
      Fahrplan ohne Gewähr, abgerufen am {{ formatDate(direct!.fetchedAt) }}
      <a href="https://www.transit.land/" target="_blank" rel="noopener noreferrer" class="text-accent underline">Quelle: Transitland</a>
    </p>
  </div>
</template>
