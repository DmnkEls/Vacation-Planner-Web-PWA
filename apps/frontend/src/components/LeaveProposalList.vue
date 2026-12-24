<script setup lang="ts">
// Empfehlung (#33): die Blöcke in der Reihenfolge des Backends – bei einem Block Alternativen (beste zuerst),
// bei mehreren die Aufteilung nach Beginn. Jede Zeile nennt freie Tage und Preis; Antippen zeigt, was den Block frei macht.
import { ref } from 'vue';
import type { LeaveProposalDto } from '../api/client';
import { formatRange } from '../lib/format';
import { freeDaysLabel, proposalDetails, ratioLabel } from '../lib/leave';
import RowChevron from './RowChevron.vue';

defineProps<{ proposals: LeaveProposalDto[] }>();
const open = ref<number | null>(null);
</script>

<template>
  <div>
    <p v-if="!proposals.length" class="row row-sub">Kein Vorschlag – für diese Urlaubstage ist kein zusammenhängender Block mehr frei.</p>
    <ol v-else class="group list-none p-0" aria-label="Vorschläge">
      <li v-for="(p, i) in proposals" :key="p.startDate + p.endDate">
        <button type="button" class="row w-full text-left active:bg-fill" :aria-expanded="open === i" @click="open = open === i ? null : i">
          <span class="min-w-0 flex-1">
            <span class="num block">{{ formatRange(p.startDate, p.endDate) }}</span>
            <span class="row-sub num block">{{ freeDaysLabel(p.freeDays) }}</span>
          </span>
          <span class="num shrink-0"><span class="font-semibold">{{ p.leaveDays }}</span> <span class="row-sub">{{ p.leaveDays === 1 ? 'Urlaubstag' : 'Urlaubstage' }}</span></span>
          <RowChevron class="transition-transform" :class="{ 'rotate-90': open === i }" />
        </button>
        <div v-if="open === i" class="row-sub px-4 pb-3">
          <p>{{ ratioLabel(p) }}</p>
          <p v-if="proposalDetails(p)" class="mt-0.5 break-words">{{ proposalDetails(p) }}</p>
        </div>
      </li>
    </ol>
  </div>
</template>
