<script setup lang="ts">
// Ladeanzeige: der Koffer aus dem App-Symbol schaukelt, das Meer darin schwappt (Zeichnung: .suitcase in style.css).
// „sm“ für Zeilen in Listen, Standard für ganze Seiten. Bei reduzierter Bewegung steht er still.
withDefaults(defineProps<{ label?: string; size?: 'sm' | 'md' }>(), { label: 'Lade …', size: 'md' });
</script>

<template>
  <div class="route-loader" :class="size" role="status">
    <div class="suitcase" aria-hidden="true">
      <div class="suitcase-in">
        <i class="suitcase-sun" />
        <div class="suitcase-sea"><i class="suitcase-wave" /><i class="suitcase-wave" /></div>
      </div>
      <svg viewBox="-170 -204 340 331">
        <path stroke-width="28" d="M-66-111v-38a36 36 0 0 1 36-36h60a36 36 0 0 1 36 36v38" />
        <rect x="-158" y="-115" width="316" height="230" rx="52" stroke-width="24" />
      </svg>
    </div>
    <span class="label">{{ label }}</span>
  </div>
</template>

<style scoped>
/* Erst nach einem Moment sichtbar: Bei kurzen Ladezeiten blitzt der Koffer nicht auf */
.route-loader { display: flex; flex-direction: column; align-items: center; gap: 20px; padding-block: 2rem; animation: loader-in 0.2s 0.15s both; }
.route-loader .suitcase { --w: 130px; flex-shrink: 0; transform-origin: 50% 100%; animation: loader-rock 2.1s ease-in-out infinite; }
.route-loader .suitcase-sea { animation: loader-slosh 2.1s ease-in-out infinite; }
.route-loader .label { font-size: 1.0625rem; color: var(--color-muted, #8a8a8e); }
.route-loader.sm { flex-direction: row; gap: 12px; padding-block: 0.25rem; }
.route-loader.sm .suitcase { --w: 32px; }
.route-loader.sm .label { min-width: 0; font-size: inherit; }

@keyframes loader-in { from { opacity: 0; } }
@keyframes loader-rock { 0%, 100% { transform: rotate(-5deg); } 50% { transform: rotate(5deg); } }
/* Das Wasser hinkt dem Koffer um eine Viertelschwingung hinterher */
@keyframes loader-slosh { 0%, 100% { transform: rotate(-2deg); } 25% { transform: rotate(11deg); } 50% { transform: rotate(2deg); } 75% { transform: rotate(-11deg); } }
@media (prefers-reduced-motion: reduce) {
  .route-loader, .route-loader .suitcase, .route-loader .suitcase-sea { animation: none; }
}
</style>
