<script setup lang="ts">
/**
 * Wetter-Symbol als Inline-SVG: sieht auf jedem Gerät gleich aus (Emoji fehlen je nach Gerät) und färbt sich im
 * Dunkelmodus mit. `kind` kommt aus `describeCode(code).icon`.
 */
defineProps<{ kind: string; label: string; size?: number }>();

const sun = '#f0a51c';
/** Wolkenkontur: Bogen links (kleiner Buckel), großer Buckel, flache Unterseite. */
const cloud = 'M19 47h27a9 9 0 0 0 1.2-17.9A14 14 0 0 0 20.4 26 10 10 0 0 0 19 47z';
</script>

<template>
  <svg
    :width="size ?? 36" :height="size ?? 36" viewBox="0 0 64 64" role="img" :aria-label="label"
    fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" class="shrink-0"
  >
    <!-- Sonne: ganz bei „Sonnig“, halb hinter der Wolke sonst -->
    <g v-if="kind === 'sun'">
      <circle cx="32" cy="32" r="11" :fill="sun" stroke="none" />
      <g :stroke="sun">
        <line x1="32" y1="8" x2="32" y2="15" /><line x1="32" y1="49" x2="32" y2="56" />
        <line x1="8" y1="32" x2="15" y2="32" /><line x1="49" y1="32" x2="56" y2="32" />
        <line x1="15" y1="15" x2="20" y2="20" /><line x1="44" y1="44" x2="49" y2="49" />
        <line x1="15" y1="49" x2="20" y2="44" /><line x1="44" y1="20" x2="49" y2="15" />
      </g>
    </g>
    <g v-else-if="kind === 'partly' || kind === 'showers' || kind === 'variable'">
      <circle cx="24" cy="22" r="9" :fill="sun" stroke="none" />
      <g :stroke="sun">
        <line x1="24" y1="4" x2="24" y2="9" /><line x1="6" y1="22" x2="11" y2="22" />
        <line x1="11" y1="9" x2="15" y2="13" /><line x1="33" y1="13" x2="37" y2="9" />
      </g>
    </g>

    <!-- Wolke -->
    <g v-if="kind !== 'sun'">
      <path :d="cloud" fill="var(--c-surface)" />
    </g>

    <!-- Nebel -->
    <g v-if="kind === 'fog'">
      <line x1="17" y1="54" x2="47" y2="54" /><line x1="22" y1="59" x2="42" y2="59" />
    </g>
    <!-- Regen: kurz und fein bei Niesel, länger bei Regen, mit Sonne bei Schauern -->
    <g v-if="kind === 'drizzle'" stroke="var(--c-accent-text)">
      <line x1="24" y1="52" x2="23" y2="55" /><line x1="33" y1="52" x2="32" y2="55" /><line x1="42" y1="52" x2="41" y2="55" />
    </g>
    <g v-else-if="kind === 'rain' || kind === 'showers'" stroke="var(--c-accent-text)">
      <line x1="24" y1="51" x2="21" y2="59" /><line x1="34" y1="51" x2="31" y2="59" /><line x1="44" y1="51" x2="41" y2="59" />
    </g>
    <!-- Schnee -->
    <g v-else-if="kind === 'snow'">
      <circle cx="24" cy="55" r="2.2" fill="currentColor" stroke="none" />
      <circle cx="34" cy="58" r="2.2" fill="currentColor" stroke="none" />
      <circle cx="44" cy="55" r="2.2" fill="currentColor" stroke="none" />
    </g>
    <!-- Gewitter -->
    <g v-else-if="kind === 'storm'">
      <path d="M34 49l-6 8h7l-5 7" :stroke="sun" />
    </g>
  </svg>
</template>
