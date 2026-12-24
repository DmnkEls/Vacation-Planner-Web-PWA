<script setup lang="ts">
import FormBody from '../components/FormBody.vue';
import FormField from '../components/FormField.vue';
import PageHead from '../components/PageHead.vue';
import RouteLoader from '../components/RouteLoader.vue';
import RowChevron from '../components/RowChevron.vue';
import SegmentedTabs from '../components/SegmentedTabs.vue';
import Sheet from '../components/Sheet.vue';
// Urlaubstage (#33) – rein persönlich: Kontingent und Verplanung je Jahr, eigene Einträge und die Empfehlung
// der besten freien Blöcke, je ein Reiter. Reisen mit festem Zeitraum zählt das Backend automatisch, hier steht nur das Ergebnis.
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

const TABS = [{ id: 'overview', label: 'Übersicht' }, { id: 'proposal', label: 'Empfehlung' }] as const;
const tab = ref<(typeof TABS)[number]['id']>('overview');
const searchOpen = ref(false);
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
    searchOpen.value = false;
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
    <PageHead title="Urlaubstage" more="phone">
      <button type="button" class="btn-round" aria-label="Einstellungen" :disabled="!data" @click="settingsOpen = true">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M4 7h9M17 7h3M4 17h3M11 17h9" /><circle cx="15" cy="7" r="2.2" /><circle cx="9" cy="17" r="2.2" /></svg>
      </button>
    </PageHead>
    <SegmentedTabs v-model="tab" class="mt-2 lg:max-w-md" :tabs="TABS" label="Urlaubstage" prefix="leave" />

    <!-- Jahreswahl: Einstellungen und Verplanung gelten je Jahr -->
    <div class="flex items-center justify-between lg:max-w-md">
      <button type="button" class="btn-plain !min-w-[44px] !px-3" :aria-label="`${year - 1} anzeigen`" @click="stepYear(-1)"><RowChevron class="rotate-180 !text-accent" /></button>
      <span class="num text-[1.0625rem] font-semibold" aria-live="polite">{{ year }}</span>
      <button type="button" class="btn-plain !min-w-[44px] !px-3" :aria-label="`${year + 1} anzeigen`" @click="stepYear(1)"><RowChevron class="!text-accent" /></button>
    </div>

    <p v-if="loadError" class="error-text">{{ loadError }}</p>
    <RouteLoader v-else-if="!data" class="mt-8" />

    <div v-else id="leave-panel" role="tabpanel" :aria-labelledby="`leave-tab-${tab}`">
      <template v-if="tab === 'overview'">
      <div class="card p-4" aria-live="polite">
        <p class="flex flex-wrap items-center gap-x-1.5 text-[1.25rem] font-semibold leading-snug" :class="remaining < 0 ? 'text-danger' : ''">{{ remainingHeadline(data.summary) }}<InfoTip term="leaveQuota" /></p>
        <p v-if="plannedBreakdown(data.summary)" class="row-sub mt-1">{{ plannedBreakdown(data.summary) }}</p>
        <template v-if="!data.settingsConfigured">
          <p class="row-sub mt-1">Noch keine Einstellungen – gerechnet wird mit 30 Urlaubstagen, Montag bis Freitag und den bundesweiten Feiertagen.</p>
          <button class="btn btn-tinted mt-3" @click="settingsOpen = true">Kontingent festlegen</button>
        </template>
        <p v-else-if="data.settings.subdivision" class="row-sub mt-1">Feiertage: {{ data.settings.subdivision.toUpperCase() }}</p>
      </div>

      <!-- Verplante Reisen: zählt das Backend automatisch aus dem festen Zeitraum -->
      <p class="section-label">Verplante Reisen</p>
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
      <p v-else class="card row row-sub">Noch nichts verplant – Reisen mit festem Zeitraum zählen automatisch mit.</p>

      <!-- Eigene Einträge: Urlaubstage ohne Reise und Sperrtage -->
      <p class="section-label flex flex-wrap items-center gap-x-1.5">
        Eigene Einträge<InfoTip term="leaveBlocked" />
        <button type="button" class="btn-plain hit-44 ml-auto !min-h-0 !px-0 !text-[0.9375rem] font-semibold normal-case tracking-normal" @click="entryOpen = true">Hinzufügen</button>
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
      <p v-else class="card row row-sub">Noch keine Einträge – trag Urlaubstage ohne Reise oder Sperrtage ein.</p>
      </template>

      <!-- Empfehlung: Restkontingent oder Wunsch, ein Block oder mehrere -->
      <template v-else>
        <p class="section-label !mt-1 flex flex-wrap items-center gap-x-1.5 !normal-case">
          {{ recommendation?.proposals.length ? recommendationHeadline(recommendation, recommendation.proposals.length) : 'Beste Blöcke' }}<InfoTip term="leaveProposal" />
          <button type="button" class="btn-plain hit-44 ml-auto !min-h-0 !px-0 !text-[0.9375rem] font-semibold" @click="searchOpen = true">Ändern</button>
        </p>
        <p v-if="recoError && !searchOpen" class="error-text">{{ recoError }}</p>
        <template v-else-if="recommendation">
          <LeaveProposalList :proposals="recommendation.proposals" />
          <p v-if="recommendation.note" class="row-sub mt-2 px-4">{{ recommendation.note }}</p>
        </template>
        <RouteLoader v-else-if="reco.pending.value" size="sm" label="Suche …" class="mt-3" />
      </template>
      <p v-if="!data.holidaysAvailable" class="row-sub mt-2 px-4">Feiertage sind gerade nicht erreichbar – gerechnet wird nur mit Wochenenden und deinen Arbeitstagen.</p>
    </div>

    <Sheet v-if="searchOpen" form title="Empfehlung" @close="searchOpen = false">
      <FormBody submit-label="Suchen" :error="recoError" :pending="reco.pending.value" @submit="recommend">
        <FormField v-slot="{ attrs }" name="days" label="Urlaubstage" optional :hint="`Leer heißt: alle übrigen (${remaining})`">
          <input v-bind="attrs" v-model="recoForm.days" inputmode="numeric" placeholder="z. B. 5" class="field num" autocomplete="off" />
        </FormField>
        <FormField v-slot="{ attrs }" name="blocks" label="Aufteilen in">
          <select v-bind="attrs" v-model="recoForm.blocks" class="field">
            <option v-for="n in MAX_BLOCKS" :key="n" :value="String(n)">{{ n === 1 ? 'einen Block' : `${n} Blöcke` }}</option>
          </select>
        </FormField>
      </FormBody>
    </Sheet>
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
