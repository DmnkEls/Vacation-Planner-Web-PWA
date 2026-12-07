<script setup lang="ts">
// Ladeanzeige im Stil des App-Icons: Die Route baut sich Punkt für Punkt auf, der Pin wippt.
// „sm“ für Zeilen in Listen, Standard für ganze Seiten. Bei reduzierter Bewegung steht das Icon still.
withDefaults(defineProps<{ label?: string; size?: 'sm' | 'md' }>(), { label: 'Lade …', size: 'md' });

// Punkte entlang der Route im Icon (Abstand wie die gepunktete Linie, siehe public/favicon.svg)
const DOTS = [[49.5, 121.5], [58.5, 112.8], [68.9, 106], [81.5, 105.4], [93.7, 102.7]] as const;
</script>

<template>
  <div class="route-loader" :class="size" role="status">
    <svg viewBox="0 0 160 160" aria-hidden="true">
      <rect width="160" height="160" rx="36" fill="#f4eee3" />
      <circle class="ring" cx="34.5" cy="125.5" r="7" fill="none" stroke="#1f3a33" stroke-width="3.5" />
      <circle v-for="([x, y], i) in DOTS" :key="i" class="dot" :style="{ animationDelay: `${i * 0.14}s` }"
              :cx="x" :cy="y" r="3.4" fill="#1f3a33" />
      <g class="pin">
        <path d="M108.5 27.5c-14 0-24 10-24 23 0 17 24 39 24 39s24-22 24-39c0-13-10-23-24-23Z" fill="#1f3a33" />
        <circle class="gem" cx="108.5" cy="50.5" r="8" fill="#c08a4a" />
      </g>
    </svg>
    <span class="label">{{ label }}</span>
  </div>
</template>

<style scoped>
.route-loader { display: flex; flex-direction: column; align-items: center; gap: 12px; padding: 2rem 0; }
.route-loader svg { width: 56px; height: 56px; border-radius: 13px; box-shadow: 0 6px 18px rgb(31 58 51 / 0.14); }
.route-loader .label { font-size: 0.9375rem; color: var(--color-muted, #8a8a8e); }
.route-loader.sm { flex-direction: row; gap: 10px; padding: 0.25rem 0; }
.route-loader.sm svg { width: 24px; height: 24px; border-radius: 6px; box-shadow: none; }
.route-loader.sm .label { font-size: inherit; }

/* Ein Zyklus 1,8 s: Punkte erscheinen nacheinander, Pin landet, alles blendet sanft zurück */
.dot { opacity: 0.15; animation: vp-dot 1.8s ease-in-out infinite; }
.pin { transform-box: fill-box; transform-origin: 50% 100%; animation: vp-bob 1.8s ease-in-out infinite; }
.gem { transform-box: fill-box; transform-origin: center; animation: vp-gem 1.8s ease-in-out infinite; }
.ring { transform-box: fill-box; transform-origin: center; animation: vp-ring 1.8s ease-in-out infinite; }
@keyframes vp-dot { 0%, 8% { opacity: 0.15; } 22%, 70% { opacity: 1; } 90%, 100% { opacity: 0.15; } }
@keyframes vp-bob { 0%, 45% { transform: translateY(-6px); } 60% { transform: translateY(0) scale(1.04, 0.94); }
  70% { transform: translateY(-1.5px); } 80%, 100% { transform: translateY(0); } }
@keyframes vp-gem { 0%, 60% { transform: scale(0.6); } 72% { transform: scale(1.15); } 82%, 100% { transform: scale(1); } }
@keyframes vp-ring { 0% { transform: scale(0.85); } 12% { transform: scale(1.1); } 24%, 100% { transform: scale(1); } }
@media (prefers-reduced-motion: reduce) {
  .dot, .pin, .gem, .ring { animation: none; opacity: 1; transform: none; }
}
</style>
