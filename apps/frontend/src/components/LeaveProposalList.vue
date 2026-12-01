<script setup lang="ts">
// Empfehlung (#33): die Blöcke in der Reihenfolge des Backends – bei einem Block Alternativen (beste zuerst),
// bei mehreren die Aufteilung nach Beginn. Jede Zeile nennt Preis, freie Tage und was den Block frei macht.
import type { LeaveProposalDto } from '../api/client';
import { proposalDetails, proposalHeadline, proposalRange } from '../lib/leave';

defineProps<{ proposals: LeaveProposalDto[] }>();
</script>

<template>
  <div>
    <p v-if="!proposals.length" class="row row-sub">Kein Vorschlag – für diese Urlaubstage ist kein zusammenhängender Block mehr frei.</p>
    <ol v-else class="group list-none p-0" aria-label="Vorschläge">
      <li v-for="(p, i) in proposals" :key="p.startDate + p.endDate" class="row gap-3">
        <span class="num flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-accent text-[0.8125rem] font-semibold text-white" aria-hidden="true">{{ i + 1 }}</span>
        <div class="min-w-0 flex-1">
          <p class="num">{{ proposalRange(p) }}</p>
          <p class="row-sub break-words">{{ proposalHeadline(p) }}</p>
          <p v-if="proposalDetails(p)" class="row-sub break-words">{{ proposalDetails(p) }}</p>
        </div>
      </li>
    </ol>
  </div>
</template>
