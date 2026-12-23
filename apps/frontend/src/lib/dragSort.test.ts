// @vitest-environment happy-dom
import { createApp, defineComponent, h } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { dropIndex, rowShift, useDragSort } from './dragSort';

const rows = [{ top: 0, height: 60 }, { top: 60, height: 100 }, { top: 160, height: 60 }];

describe('Platz beim Ziehen', () => {
  it('überholt die Nachbarin ab deren Mitte', () => {
    expect([0, 49, 51, 129, 131, 160].map((dy) => dropIndex(rows, 0, dy))).toEqual([0, 0, 1, 1, 2, 2]);
    expect([-49, -51, -129, -131, -160].map((dy) => dropIndex(rows, 2, dy))).toEqual([2, 1, 1, 0, 0]);
  });
  it('lässt die übersprungenen Zeilen um die Höhe der gezogenen aufrücken', () => {
    expect([0, 1, 2].map((i) => rowShift(60, 0, 2, i))).toEqual([0, -60, -60]);
    expect([0, 1, 2].map((i) => rowShift(60, 2, 1, i))).toEqual([0, 60, 0]);
  });
});

describe('useDragSort', () => {
  let unmount = () => {};
  afterEach(() => unmount());
  function setup() {
    const drop = vi.fn();
    const tap = vi.fn();
    let drag!: ReturnType<typeof useDragSort>;
    const els = rows.map((r) => ({ getBoundingClientRect: () => r }) as unknown as HTMLElement);
    const app = createApp(defineComponent({ setup() { drag = useDragSort({ rows: () => els, drop, tap }); return () => h('div'); } }));
    app.mount(document.createElement('div'));
    unmount = () => app.unmount();
    const at = (clientY: number) => ({ button: 0, pointerId: 1, clientY, currentTarget: document.createElement('span') }) as unknown as PointerEvent;
    return { drag, drop, tap, at };
  }

  it('meldet den neuen Platz und bleibt in der Liste', () => {
    const { drag, drop, tap, at } = setup();
    drag.start(at(300), 0);
    drag.move(at(900));
    expect(drag.style(0)).toEqual({ transform: 'translateY(160px)' });
    expect(drag.style(1)).toEqual({ transform: 'translateY(-60px)' });
    drag.end();
    expect(drop).toHaveBeenCalledExactlyOnceWith(0, 2);
    expect(tap).not.toHaveBeenCalled();
    expect(drag.style(0)).toBeUndefined();
  });
  it('unterscheidet Antippen und Ziehen', () => {
    const { drag, drop, tap, at } = setup();
    drag.start(at(300), 1);
    drag.move(at(303));
    drag.end();
    expect(tap).toHaveBeenCalledExactlyOnceWith(1);
    drag.start(at(300), 1);
    drag.move(at(320));
    drag.end();
    expect(tap).toHaveBeenCalledTimes(1);
    expect(drop).not.toHaveBeenCalled();
  });
  it('bricht mit Escape und bei einer Unterbrechung ab', () => {
    const { drag, drop, at } = setup();
    drag.start(at(300), 0);
    drag.move(at(500));
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    drag.end();
    drag.start(at(300), 0);
    drag.move(at(500));
    drag.cancel();
    drag.end();
    expect(drop).not.toHaveBeenCalled();
  });
});
