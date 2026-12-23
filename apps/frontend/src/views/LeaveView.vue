<script setup lang="ts">
import BackLink from '../components/BackLink.vue';
import RouteLoader from '../components/RouteLoader.vue';
// Urlaubstage (#33) – rein persönlich: Kontingent und Verplanung je Jahr, eigene Einträge und die Empfehlung
// der besten freien Blöcke. Reisen mit festem Zeitraum zählt das Backend automatisch, hier steht nur das Ergebnis.
import { computed, onMounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { api, type LeaveEntryDto, type LeaveRecommendationDto, type LeaveSettingsDto, type YearLeaveDto } from '../api/client';
import { useAction } from '../lib/useAction';
import { useReloadOnSync } from '../lib/useReloadOnSync';
import { formatDate, formatRange, todayIso } from '../lib/format';
import {
  entriesSorted, leaveEntryLabel, leaveDaysLabel, MAX_BLOCKS, plannedBreakdown, recommendationHeadline, remainingHeadline,
  toRecommendationQuery,
} from '../lib/leave';
import LeaveProposalList from '../components/LeaveProposalList.vue';
import LeaveSettingsSheet from '../components/LeaveSettingsSheet.vue';
import LeaveEntrySheet from '../components/LeaveEntrySheet.vue';
import ConfirmSheet from '../components/ConfirmSheet.vue';
import InfoTip from '../components/InfoTip.vue';

const year = ref(Number(todayIso().slice(0, 4)));
const data = ref<YearLeaveDto | null>(null);
const loadError = ref<string | null>(null);

const recommendation = ref<LeaveRecommendationDto | null>(null);
const recoError = ref<string | null>(null);
const recoForm = ref({ days: '', blocks: '1' });
const reco = useAction();

const settingsOpen = ref(false);
const entryOpen = ref(false);
const toDelete = ref<LeaveEntryDto | null>(null);
const del = useAction();

const entries = computed(() => (data.value ? entriesSorted(data.value.entries) : []));
const remaining = computed(() => data.value?.summary.remaining ?? 0);

async function load() {
  try {
    data.value = await api.leaveYear(year.value);
    loadError.value = null;
  } catch (e) {
    loadError.value = (e as Error).message;
  }
}

/** Vorschläge suchen – ohne Angaben das Restkontingent in einem Block. */
async function recommend() {
  const result = await reco.run(async () => {
    const query = toRecommendationQuery(recoForm.value.days, recoForm.value.blocks, remaining.value);
    if (query.query === null) throw new Error(query.error);
    return api.recommendLeave(year.value, query.query.days, query.query.blocks);
  });
  if (result) {
    recommendation.value = result;
    recoError.value = null;
  } else {
    recoError.value = reco.error.value;
  }
}

onMounted(async () => {
  await load();
  await recommend();
});
useReloadOnSync(load);
watch(year, async () => {
  recommendation.value = null;
  recoForm.value = { days: '', blocks: '1' };
  await load();
  await recommend();
});

function onSettingsSaved(settings: LeaveSettingsDto) {
  if (data.value) {
    data.value = { ...data.value, settings, settingsConfigured: true };
  }
  void load();
  void recommend(); // Region und Arbeitstage ändern, was ein Block kostet
}

async function onEntrySaved() {
  await load();
  await recommend(); // ein neuer Sperrtag verschiebt die Vorschläge
}

async function doDelete() {
  const target = toDelete.value;
  if (!target) return;
  await del.run(async () => {
    await api.removeLeaveEntry(target.id);
    toDelete.value = null;
    await onEntrySaved();
  });
}

const stepYear = (delta: number) => { year.value += delta; };
</script>

<template>
  <section>
    <BackLink to="/more" label="Mehr" class="lg:hidden" />
    <div class="px-1">
      <!-- Knopf wie bei Trips und Kalender: bricht bei schmalen Bildschirmen unter den Titel, statt ihn zu überdecken -->
      <div class="flex flex-wrap items-end justify-between gap-x-3 gap-y-2">
        <h1 class="large-title">Urlaubstage</h1>
        <button class="btn btn-tinted hit-44 mb-1 !min-h-[36px] !px-4 !text-[0.9375rem]" @click="settingsOpen = true">Einstellungen</button>
      </div>
      <p class="row-sub mt-1 flex flex-wrap items-center gap-x-1.5">Kontingent, Verplanung und die besten Blöcke<InfoTip term="leaveQuota" /></p>
    </div>

    <!-- Jahreswahl: Einstellungen und Verplanung gelten je Jahr -->
    <div class="mt-4 flex items-center justify-between">
      <button class="btn btn-plain !min-h-[44px] !min-w-[44px] !px-3" :aria-label="`${year - 1} anzeigen`" @click="stepYear(-1)">
        <svg width="8" height="14" viewBox="0 0 8 14" fill="none" aria-hidden="true"><path d="M7 1L1 7l6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      </button>
      <span class="num text-[1.0625rem] font-semibold">{{ year }}</span>
      <button class="btn btn-plain !min-h-[44px] !min-w-[44px] !px-3" :aria-label="`${year + 1} anzeigen`" @click="stepYear(1)">
        <svg width="8" height="14" viewBox="0 0 8 14" fill="none" aria-hidden="true"><path d="M1 1l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      </button>
    </div>

    <p v-if="loadError" class="error-text mt-4">{{ loadError }}</p>
    <RouteLoader v-else-if="!data" class="mt-8" />

    <template v-else>
      <div class="card mt-4 p-5" aria-live="polite">
        <p class="text-[1.375rem] font-semibold leading-snug break-words" :class="remaining < 0 ? 'text-danger' : ''">{{ remainingHeadline(data.summary) }}</p>
        <p v-if="plannedBreakdown(data.summary)" class="row-sub mt-1">{{ plannedBreakdown(data.summary) }}</p>
        <template v-if="!data.settingsConfigured">
          <p class="row-sub mt-2">Noch keine Einstellungen – gerechnet wird mit 30 Urlaubstagen, Montag bis Freitag und den bundesweiten Feiertagen.</p>
          <button class="btn btn-tinted mt-3" @click="settingsOpen = true">Kontingent festlegen</button>
        </template>
        <p v-else-if="data.settings.subdivision" class="row-sub mt-1">Feiertage: {{ data.settings.subdivision.toUpperCase() }}</p>
      </div>
      <p v-if="!data.holidaysAvailable" class="row-sub mt-2 px-1">Feiertage sind gerade nicht erreichbar – gerechnet wird nur mit Wochenenden und deinen Arbeitstagen.</p>

      <!-- Verplante Reisen: zählt das Backend automatisch aus dem festen Zeitraum -->
      <p class="section-label mt-5">Verplante Reisen</p>
      <ul v-if="data.trips.length" class="group">
        <li v-for="t in data.trips" :key="t.tripId">
          <RouterLink :to="{ name: 'trip', params: { id: t.tripId } }" class="row block">
            <span class="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span class="break-words font-medium">{{ t.title }}</span>
              <span class="chip">{{ leaveDaysLabel(t.leaveDays) }}</span>
            </span>
            <span class="row-sub block">{{ formatRange(t.startDate, t.endDate) }}</span>
          </RouterLink>
        </li>
      </ul>
      <p v-else class="row row-sub">Noch nichts verplant – Reisen mit festem Zeitraum zählen automatisch mit.</p>

      <!-- Eigene Einträge: Urlaubstage ohne Reise und Sperrtage -->
      <p class="section-label mt-5 flex items-center justify-between">
        <span class="flex flex-wrap items-center gap-x-1.5">Eigene Einträge<InfoTip term="leaveBlocked" /></span>
        <button class="btn btn-tinted" @click="entryOpen = true">Hinzufügen</button>
      </p>
      <ul v-if="entries.length" class="group">
        <li v-for="e in entries" :key="e.id" class="row gap-2">
          <div class="min-w-0 flex-1">
            <p class="break-words" :class="e.kind === 'BLOCKED' ? '' : 'font-medium'">{{ leaveEntryLabel(e) }}</p>
          </div>
          <button class="btn btn-plain !min-h-[44px] shrink-0 !px-1.5 text-danger" :aria-label="`${e.kind === 'LEAVE' ? 'Urlaubstag' : 'Sperrtag'} am ${e.date} löschen`" :disabled="del.pending.value" @click="toDelete = e">
            <span class="text-[1.125rem] leading-none" aria-hidden="true">✕</span>
          </button>
        </li>
      </ul>
      <p v-else class="row row-sub">Noch keine Einträge – trag Urlaubstage ohne Reise oder Sperrtage ein.</p>

      <!-- Empfehlung: Restkontingent oder Wunsch, ein Block oder mehrere -->
      <p class="section-label mt-5 flex items-center gap-x-1.5">Empfehlung<InfoTip term="leaveProposal" /></p>
      <form class="card mt-3 p-4" @submit.prevent="recommend">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-[minmax(0,1.25fr)_minmax(0,0.75fr)_auto] sm:items-end">
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Urlaubstage <span class="row-sub">· leer = Restkontingent ({{ remaining }})</span></span>
            <input v-model="recoForm.days" inputmode="numeric" placeholder="z. B. 5" class="field num" autocomplete="off" />
          </label>
          <label class="block">
            <span class="mb-1 block text-[0.8125rem] font-medium">Blöcke</span>
            <select v-model="recoForm.blocks" class="field">
              <option v-for="n in MAX_BLOCKS" :key="n" :value="String(n)">{{ n === 1 ? 'ein Block' : `${n} Blöcke` }}</option>
            </select>
          </label>
          <button type="submit" class="btn btn-primary" :disabled="reco.pending.value">Suchen</button>
        </div>
      </form>

      <p v-if="recoError" class="error-text mt-3">{{ recoError }}</p>
      <template v-else-if="recommendation">
        <p v-if="recommendation.note" class="row-sub mt-3 px-1">{{ recommendation.note }}</p>
        <template v-if="recommendation.proposals.length">
          <p class="row-sub mt-3 px-1">{{ recommendationHeadline(recommendation, recommendation.proposals.length) }}</p>
          <div class="mt-2">
            <LeaveProposalList :proposals="recommendation.proposals" />
          </div>
        </template>
        <LeaveProposalList v-else :proposals="[]" class="mt-2" />
      </template>
      <RouteLoader v-else-if="reco.pending.value" size="sm" label="Suche …" class="mt-3" />
    </template>

    <LeaveSettingsSheet v-if="settingsOpen && data" :year="year" :settings="data.settings" @close="settingsOpen = false" @saved="onSettingsSaved" />
    <LeaveEntrySheet v-if="entryOpen" :year="year" @close="entryOpen = false" @saved="onEntrySaved" />
    <ConfirmSheet
      v-if="toDelete"
      title="Eintrag löschen?"
      :message="`${toDelete.kind === 'LEAVE' ? 'Urlaubstag' : 'Sperrtag'} am ${formatDate(toDelete.date, true)} wird aus ${year} entfernt.`"
      confirm-label="Löschen"
      :pending="del.pending.value"
      :error="del.error.value"
      @confirm="doDelete"
      @close="toDelete = null"
    />
  </section>
</template>
