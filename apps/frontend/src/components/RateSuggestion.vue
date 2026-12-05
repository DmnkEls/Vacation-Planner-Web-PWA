<script setup lang="ts">
// Tageskurs der EZB als Vorschlag unter einem Kursfeld (#110). Übernommen wird nur auf Tipp: Was Anbieter oder
// Bank tatsächlich rechnen, kann abweichen, und ein eingetragener Kurs geht immer vor.
import { ref, watch } from 'vue';
import { api, type ExchangeRateDto } from '../api/client';
import { formatRate, formatRateDate } from '../lib/exchangeRate';

const props = defineProps<{ from: string; to: string }>();
const emit = defineEmits<{ apply: [rate: string] }>();

const suggestion = ref<ExchangeRateDto | null>(null);
const failed = ref(false);
let asked = 0;

watch(
  () => [props.from.trim().toUpperCase(), props.to.trim().toUpperCase()] as const,
  async ([from, to]) => {
    const mine = ++asked;
    suggestion.value = null;
    failed.value = false;
    if (!/^[A-Z]{3}$/.test(from) || !/^[A-Z]{3}$/.test(to) || from === to) return;
    try {
      const rate = await api.exchangeRate(from, to);
      if (mine === asked) suggestion.value = rate;
    } catch {
      if (mine === asked) failed.value = true;
    }
  },
  { immediate: true },
);
</script>

<template>
  <span v-if="suggestion" class="row-sub mt-1 flex flex-wrap items-center gap-x-2">
    <span>Tageskurs der {{ suggestion.source }} vom {{ formatRateDate(suggestion.date) }}: 1 {{ suggestion.from }} = {{ formatRate(suggestion.rate) }} {{ suggestion.to }}</span>
    <button type="button" class="btn-plain" @click="emit('apply', formatRate(suggestion.rate))">Übernehmen</button>
  </span>
  <span v-else-if="failed" class="row-sub mt-1 block">Kein Tageskurs verfügbar – trag ein, was Anbieter oder Bank rechnen.</span>
</template>
