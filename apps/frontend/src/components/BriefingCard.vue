<script setup lang="ts">
import RouteLoader from './RouteLoader.vue';
// Reise-Briefing (#118) für den Ort einer Unterkunft: lädt erst beim Aufklappen (das Backend fragt dafür
// OpenStreetMap und Wikivoyage). Feste Daten aus einer Tabelle im Backend, Hinweise aus Wikivoyage mit Quelle.
import { ref } from 'vue';
import { api, type BriefingDto } from '../api/client';
import { emergencyLabel, needsAdapter, plugLabel, TIPPING_LABELS } from '../lib/briefing';

const props = defineProps<{ lat: number; lon: number }>();

const open = ref(false);
const state = ref<'idle' | 'loading' | 'ok' | 'none' | 'error'>('idle');
const data = ref<BriefingDto | null>(null);

async function toggle() {
  open.value = !open.value;
  if (!open.value || state.value === 'ok' || state.value === 'none' || state.value === 'loading') return;
  state.value = 'loading';
  try {
    const result = await api.briefing(props.lat, props.lon);
    data.value = result ?? null;
    state.value = result ? 'ok' : 'none';
  } catch {
    state.value = 'error';
  }
}
</script>

<template>
  <section class="mt-5" aria-label="Reise-Briefing">
    <button
      type="button"
      class="btn btn-tinted btn-block"
      :aria-expanded="open"
      aria-controls="briefing-body"
      @click="toggle"
    >{{ open ? 'Landesinfos ausblenden' : 'Landesinfos: Strom, Notruf, Trinkgeld' }}</button>

    <div v-if="open" id="briefing-body" class="card mt-3 p-4" aria-live="polite">
      <RouteLoader v-if="state === 'loading'" size="sm" label="Wird geladen …" />
      <p v-else-if="state === 'none'" class="row-sub">Für diesen Ort ist kein Land bekannt.</p>
      <template v-else-if="state === 'error'">
        <p class="error-text">Die Landesinfos ließen sich gerade nicht laden.</p>
        <button type="button" class="btn btn-tinted btn-block mt-3" @click="state = 'idle'; open = false; toggle()">Erneut versuchen</button>
      </template>
      <template v-else-if="data">
        <p class="font-semibold">{{ data.countryName }}</p>
        <dl class="mt-2 grid gap-2">
          <div v-if="data.currency">
            <dt class="row-sub">Währung</dt>
            <dd>{{ data.currencyName }} ({{ data.currency }})</dd>
          </div>
          <template v-if="data.facts">
            <div>
              <dt class="row-sub">Steckdosen</dt>
              <dd>{{ plugLabel(data.facts) }}<span v-if="needsAdapter(data.facts.plugs)" class="chip chip-accent ml-2">Adapter nötig</span></dd>
            </div>
            <div>
              <dt class="row-sub">Notruf</dt>
              <dd class="num">{{ emergencyLabel(data.facts) }}</dd>
            </div>
            <div>
              <dt class="row-sub">Trinkgeld</dt>
              <dd>{{ TIPPING_LABELS[data.facts.tipping] }} – {{ data.facts.tippingNote }}</dd>
            </div>
          </template>
        </dl>
        <p v-if="data.facts" class="row-sub mt-2">Angaben ohne Gewähr – vor der Reise kurz prüfen.</p>
        <p v-else class="row-sub mt-2">Für dieses Land gibt es noch keine festen Angaben zu Strom, Notruf und Trinkgeld.</p>

        <div v-if="data.rules && data.rules.status !== 'EMPTY'" class="mt-4">
          <h3 class="font-semibold">Gut zu wissen</h3>
          <ul v-if="data.rules.items.length" class="mt-1 grid list-disc gap-1 pl-5 text-[0.9375rem]">
            <li v-for="r in data.rules.items" :key="r">{{ r }}</li>
          </ul>
          <p v-if="data.rules.items.length" class="row-sub mt-1">Maschinell zusammengefasst aus Wikivoyage – die Abschnitte unten sind die Quelle.</p>
          <p v-else class="row-sub mt-1">Eine kurze Zusammenfassung der Verhaltensregeln kommt heute Nacht.</p>
        </div>

        <div v-if="data.sections.length" class="mt-4 grid gap-2">
          <details v-for="s in data.sections" :key="s.title" class="rounded-[var(--radius-card)] bg-canvas p-3">
            <summary class="min-h-[44px] cursor-pointer font-medium leading-[44px]">{{ s.title }}</summary>
            <p class="mt-1 whitespace-pre-line text-[0.9375rem]" :lang="data.wikivoyage?.language">{{ s.text }}</p>
          </details>
        </div>
        <p v-if="data.wikivoyage" class="row-sub mt-2">
          Hinweise aus <a :href="data.wikivoyage.url" target="_blank" rel="noopener noreferrer" class="text-accent underline">Wikivoyage: {{ data.wikivoyage.title }}</a>
          · {{ data.wikivoyage.license }}
        </p>
        <p v-if="data.hint" class="row-sub mt-2">{{ data.hint }}</p>
      </template>
    </div>
  </section>
</template>
