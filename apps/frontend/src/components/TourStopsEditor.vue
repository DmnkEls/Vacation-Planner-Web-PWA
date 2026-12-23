<script setup lang="ts">
// Stopps einer Tour im Aktivitäten-Formular: Namen über die Ortssuche (nach Entfernung sortiert), Uhrzeit und
// Notiz je Stopp, Reihenfolge per Pfeil, und ein optionaler Endpunkt. Ändert das Formular direkt.
import { computed } from 'vue';
import AddressSearch from './AddressSearch.vue';
import FormField from './FormField.vue';
import type { AddressHit } from '../lib/lodgings';
import { MAX_TOUR_STOPS, emptyTourStop, type ActivityForm, type TourStopForm } from '../lib/activities';

const props = defineProps<{ form: ActivityForm; start: { latitude: number; longitude: number } | null }>();
if (!props.form.stops) props.form.stops = [];

const stops = computed<TourStopForm[]>(() => props.form.stops ?? []);
const endPlace = computed({
  get: () => props.form.endPlace ?? '',
  set: (v: string) => { props.form.endPlace = v; },
});
const full = computed(() => stops.value.length >= MAX_TOUR_STOPS);

// Die Suche sortiert nach Entfernung zum vorigen Stopp; beim ersten Stopp zum Startpunkt.
function nearFor(index: number) {
  for (let j = index - 1; j >= 0; j--) {
    const s = stops.value[j];
    if (s.latitude != null && s.longitude != null) return { latitude: s.latitude, longitude: s.longitude };
  }
  return props.start;
}

function pick(s: TourStopForm, a: AddressHit) {
  s.name = a.place || a.address;
  s.latitude = a.latitude;
  s.longitude = a.longitude;
}

function pickEnd(a: AddressHit) {
  props.form.endPlace = a.place || a.address;
  props.form.endLatitude = a.latitude;
  props.form.endLongitude = a.longitude;
}

function add() {
  if (!full.value) props.form.stops!.push(emptyTourStop());
}

function move(index: number, by: number) {
  const list = props.form.stops!;
  const target = index + by;
  if (target < 0 || target >= list.length) return;
  [list[index], list[target]] = [list[target], list[index]];
}

function remove(index: number) {
  props.form.stops!.splice(index, 1);
}
</script>

<template>
  <section class="grid grid-cols-1 gap-4" aria-label="Stopps der Tour">
    <FormField v-slot="{ attrs }" name="end" label="Endpunkt" optional>
      <AddressSearch v-bind="attrs" v-model="endPlace" :near="nearFor(stops.length)" placeholder="Adresse oder Treffpunkt" @pick="pickEnd" />
    </FormField>
    <p class="form-label mt-1">Stopps in Reihenfolge</p>
    <p class="row-sub -mt-2.5">Vorschläge sind nach Entfernung zum vorigen Stopp sortiert. Uhrzeit und Notiz sind freiwillig.</p>
    <div v-for="(s, i) in stops" :key="i" class="card grid grid-cols-1 gap-3 p-4">
      <div class="-my-1.5 flex items-center justify-between gap-2">
        <span class="font-semibold">Stopp {{ i + 1 }}</span>
        <span class="flex gap-1">
          <button type="button" class="btn-plain" :disabled="i === 0" :aria-label="`Stopp ${i + 1} nach oben`" @click="move(i, -1)">↑</button>
          <button
            type="button" class="btn-plain" :disabled="i === stops.length - 1" :aria-label="`Stopp ${i + 1} nach unten`"
            @click="move(i, 1)"
          >↓</button>
          <button type="button" class="btn-plain" :aria-label="`Stopp ${i + 1} entfernen`" @click="remove(i)">Entfernen</button>
        </span>
      </div>
      <FormField v-slot="{ attrs }" :name="`stop-${i}`" label="Ort" :full-label="`Ort von Stopp ${i + 1}`">
        <AddressSearch v-bind="attrs" v-model="s.name" :near="nearFor(i)" placeholder="Adresse oder Name" @pick="(a: AddressHit) => pick(s, a)" />
      </FormField>
      <div class="grid grid-cols-2 items-start gap-3">
        <FormField v-slot="{ attrs }" :name="`stop-${i}-time`" label="Uhrzeit">
          <input v-bind="attrs" v-model="s.time" class="field num" type="time" />
        </FormField>
        <FormField v-slot="{ attrs }" :name="`stop-${i}-note`" label="Notiz">
          <input v-bind="attrs" v-model="s.note" class="field" maxlength="500" autocomplete="off" />
        </FormField>
      </div>
    </div>
    <button type="button" class="btn btn-tinted btn-block" :disabled="full" @click="add">Stopp hinzufügen</button>
    <p v-if="full" class="row-sub -mt-2">Höchstens {{ MAX_TOUR_STOPS }} Stopps je Tour.</p>
  </section>
</template>
