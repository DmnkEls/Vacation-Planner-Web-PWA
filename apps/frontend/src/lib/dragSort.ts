import { onBeforeUnmount, ref } from 'vue';

// Sortieren durch Ziehen an einem Griff. Tastatur und Vorleseprogramme sortieren über Knöpfe im Eintrag.

export interface RowBox { top: number; height: number }

/** Neuer Platz einer Zeile, die um `dy` gezogen wurde: Sie überholt eine Nachbarin, sobald ihr Rand deren Mitte passiert. */
export function dropIndex(rows: readonly RowBox[], from: number, dy: number): number {
  const mid = (i: number) => rows[i].top + rows[i].height / 2;
  const top = rows[from].top + dy;
  let to = from;
  while (to < rows.length - 1 && top + rows[from].height > mid(to + 1)) to++;
  while (to > 0 && top < mid(to - 1)) to--;
  return to;
}

/** So weit rückt Zeile `i` zur Seite, während die Zeile `from` über Platz `to` schwebt. */
export function rowShift(height: number, from: number, to: number, i: number): number {
  if (i > from && i <= to) return -height;
  return i < from && i >= to ? height : 0;
}

/** Bis hierhin gilt es als Antippen. */
const TAP_PX = 5;
/** So nah am Rand (Kopfzeile, Tab-Leiste) rollt die Seite mit. */
const EDGE = { top: 90, bottom: 130, speed: 8 };

export function useDragSort(o: { rows: () => HTMLElement[]; drop: (from: number, to: number) => void; tap: (index: number) => void }) {
  /** Platz der gezogenen Zeile; null, solange nichts gezogen wird. */
  const from = ref<number | null>(null);
  const to = ref(0);
  const dy = ref(0);
  let boxes: RowBox[] = [];
  let startY = 0;
  let clientY = 0;
  let moved = false;
  let frame = 0;
  /** Die Zeile bleibt in der Liste. */
  let min = 0;
  let max = 0;

  function update() {
    if (from.value === null) return;
    const delta = clientY + window.scrollY - startY;
    if (Math.abs(delta) > TAP_PX) moved = true;
    dy.value = moved ? Math.max(min, Math.min(max, delta)) : 0;
    to.value = dropIndex(boxes, from.value, dy.value);
  }
  function follow() {
    const up = clientY < EDGE.top && dy.value > min;
    const down = clientY > window.innerHeight - EDGE.bottom && dy.value < max;
    if (moved && (up || down)) {
      window.scrollBy(0, up ? -EDGE.speed : EDGE.speed);
      update();
    }
    frame = requestAnimationFrame(follow);
  }
  function stop() {
    cancelAnimationFrame(frame);
    window.removeEventListener('keydown', onKey);
    from.value = null;
    dy.value = 0;
  }
  function onKey(e: KeyboardEvent) {
    if (e.key === 'Escape') stop();
  }

  function start(e: PointerEvent, index: number) {
    if (e.button !== 0 || from.value !== null) return;
    (e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId);
    boxes = o.rows().map((el) => {
      const r = el.getBoundingClientRect();
      return { top: r.top + window.scrollY, height: r.height };
    });
    const last = boxes[boxes.length - 1];
    min = boxes[0].top - boxes[index].top;
    max = last.top + last.height - boxes[index].top - boxes[index].height;
    clientY = e.clientY;
    startY = clientY + window.scrollY;
    moved = false;
    from.value = index;
    to.value = index;
    window.addEventListener('keydown', onKey);
    frame = requestAnimationFrame(follow);
  }
  function move(e: PointerEvent) {
    if (from.value === null) return;
    clientY = e.clientY;
    update();
  }
  function end() {
    if (from.value === null) return;
    const [was, now] = [from.value, to.value];
    const tapped = !moved;
    stop();
    if (tapped) o.tap(was);
    else if (now !== was) o.drop(was, now);
  }
  onBeforeUnmount(stop);

  function style(i: number) {
    if (from.value === null) return undefined;
    const y = i === from.value ? dy.value : rowShift(boxes[from.value].height, from.value, to.value, i);
    return { transform: `translateY(${y}px)` };
  }
  return { from, start, move, end, cancel: stop, style };
}
