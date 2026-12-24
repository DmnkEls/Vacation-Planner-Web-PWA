// Höhe für Karte und Globus: genau so viel, wie zwischen dem Inhalt darüber und der Tab-Leiste frei ist. Eine feste
// Prozenthöhe ließ die Seite auf manchen Handys ein Stück scrollen.
import { nextTick, onMounted, onUnmounted, watch, type Ref } from 'vue';
import { offline } from '../api/client';

interface Options {
  /** Mindesthöhe in px; auf sehr niedrigen Bildschirmen scrollt die Seite dann doch. */
  min: number;
  /** Vollbild: liegt über Kopf und Leiste, es zählt nur die Bildschirmhöhe. */
  full?: Ref<boolean>;
  onChange?: () => void;
}

export function useFillHeight(el: Ref<HTMLElement | null>, { min, full, onChange }: Options) {
  function fit() {
    const box = el.value;
    if (!box) return;
    // innerHeight statt visualViewport: Die Bildschirmtastatur soll die Karte nicht schrumpfen lassen.
    let room = window.innerHeight;
    if (!full?.value) {
      const main = box.closest('main');
      room -= box.getBoundingClientRect().top + window.scrollY + (main ? parseFloat(getComputedStyle(main).paddingBottom) || 0 : 0);
    }
    const height = `${Math.max(min, Math.floor(room))}px`;
    if (box.style.height === height) return;
    box.style.height = height;
    onChange?.();
  }

  let observer: ResizeObserver | null = null;
  onMounted(() => {
    fit();
    window.addEventListener('resize', fit);
    // Meldungen oder umbrechende Zeilen über dem Element verschieben es nach unten
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(() => fit());
      observer.observe(document.body);
      if (el.value?.parentElement?.parentElement) observer.observe(el.value.parentElement.parentElement);
    }
  });
  onUnmounted(() => {
    window.removeEventListener('resize', fit);
    observer?.disconnect();
  });
  // Der Offline-Hinweis steht über dem Seiteninhalt; verschwindet er, ändert sich keine beobachtete Größe
  watch(() => [offline.online.value, offline.pending.value.length, offline.failed.value.length, full?.value], () => void nextTick(fit));
  return fit;
}
