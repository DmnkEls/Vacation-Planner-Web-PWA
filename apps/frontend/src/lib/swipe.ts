import type { Directive } from 'vue';

// Wischen in Listen: nach links löschen, nach rechts abhaken. Die Knöpfe bleiben; Wischen ist die Abkürzung.

export const SWIPE_MIN_PX = 90;
/** Beim Anfangsrand beginnt die System-Geste „zurück“; dort starten wir nicht. */
const EDGE_PX = 24;

export type SwipeDirection = 'left' | 'right';

/** Wischt der Finger weit und überwiegend waagerecht, gilt es als Wischen; sonst wird gescrollt. */
export function swipeDecision(dx: number, dy: number, min = SWIPE_MIN_PX): SwipeDirection | null {
  if (Math.abs(dy) > Math.abs(dx) * 0.6) return null;
  if (dx <= -min) return 'left';
  if (dx >= min) return 'right';
  return null;
}

export interface SwipeHandlers {
  left?: () => void;
  right?: () => void;
}

interface State { handlers: SwipeHandlers; cleanup: () => void }
const states = new WeakMap<HTMLElement, State>();

export const vSwipe: Directive<HTMLElement, SwipeHandlers> = {
  mounted(el, binding) {
    let x0 = 0, y0 = 0, tracking = false, dragging = false;
    const state: State = { handlers: binding.value ?? {}, cleanup: () => {} };
    states.set(el, state);

    const start = (e: TouchEvent) => {
      const t = e.touches[0];
      tracking = e.touches.length === 1 && t.clientX > EDGE_PX;
      dragging = false;
      x0 = t.clientX;
      y0 = t.clientY;
    };
    const move = (e: TouchEvent) => {
      if (!tracking) return;
      const dx = e.touches[0].clientX - x0;
      const dy = e.touches[0].clientY - y0;
      if (!dragging && Math.abs(dx) > 12 && Math.abs(dy) < Math.abs(dx) * 0.6) dragging = true;
      if (dragging) {
        el.style.transition = 'none';
        el.style.transform = `translateX(${Math.max(-140, Math.min(140, dx))}px)`;
      }
    };
    const end = (e: TouchEvent) => {
      if (!tracking) return;
      tracking = false;
      const t = e.changedTouches[0];
      const dir = swipeDecision(t.clientX - x0, t.clientY - y0);
      el.style.transition = 'transform 0.2s';
      el.style.transform = '';
      if (dir) state.handlers[dir]?.();
    };
    const cancel = () => { tracking = false; el.style.transition = 'transform 0.2s'; el.style.transform = ''; };

    el.addEventListener('touchstart', start, { passive: true });
    el.addEventListener('touchmove', move, { passive: true });
    el.addEventListener('touchend', end, { passive: true });
    el.addEventListener('touchcancel', cancel, { passive: true });
    state.cleanup = () => {
      el.removeEventListener('touchstart', start);
      el.removeEventListener('touchmove', move);
      el.removeEventListener('touchend', end);
      el.removeEventListener('touchcancel', cancel);
    };
  },
  updated(el, binding) {
    const s = states.get(el);
    if (s) s.handlers = binding.value ?? {};
  },
  unmounted(el) {
    states.get(el)?.cleanup();
    states.delete(el);
  },
};
