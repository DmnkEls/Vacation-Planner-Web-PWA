// @vitest-environment happy-dom
import { describe, expect, it, vi } from 'vitest';
import { swipeDecision, vSwipe } from './swipe';

describe('swipeDecision', () => {
  it('erkennt weites waagerechtes Wischen', () => {
    expect(swipeDecision(-120, 5)).toBe('left');
    expect(swipeDecision(120, -10)).toBe('right');
  });
  it('ignoriert kurze Wege', () => {
    expect(swipeDecision(-60, 0)).toBeNull();
  });
  it('ignoriert überwiegend senkrechte Bewegungen (Scrollen)', () => {
    expect(swipeDecision(-100, 90)).toBeNull();
    expect(swipeDecision(100, -80)).toBeNull();
  });
});

describe('Wisch-Direktive', () => {
  // TouchEvent mit Koordinaten, wie ihn ein Finger auslöst
  const touch = (type: string, x: number, y: number, count = 1) => {
    const t = { clientX: x, clientY: y };
    const e = new Event(type) as Event & { touches: unknown[]; changedTouches: unknown[] };
    e.touches = type === 'touchend' ? [] : Array.from({ length: count }, () => t);
    e.changedTouches = [t];
    return e;
  };
  const mount = (handlers: { left?: () => void; right?: () => void }) => {
    const el = document.createElement('div');
    vSwipe.mounted!(el, { value: handlers } as never, null as never, null as never);
    return el;
  };
  const swipe = (el: HTMLElement, from: number, to: number, dy = 0) => {
    el.dispatchEvent(touch('touchstart', from, 100));
    el.dispatchEvent(touch('touchmove', (from + to) / 2, 100 + dy / 2));
    el.dispatchEvent(touch('touchend', to, 100 + dy));
  };

  it('löst links und rechts aus und setzt die Verschiebung zurück', () => {
    const left = vi.fn();
    const right = vi.fn();
    const el = mount({ left, right });
    swipe(el, 300, 150);
    expect(left).toHaveBeenCalledOnce();
    swipe(el, 100, 260);
    expect(right).toHaveBeenCalledOnce();
    expect(el.style.transform).toBe('');
  });

  it('startet nicht am Bildschirmrand (Zurück-Geste) und nicht mit zwei Fingern', () => {
    const left = vi.fn();
    const el = mount({ left });
    el.dispatchEvent(touch('touchstart', 10, 100));
    el.dispatchEvent(touch('touchend', -200, 100));
    el.dispatchEvent(touch('touchstart', 300, 100, 2));
    el.dispatchEvent(touch('touchend', 100, 100));
    expect(left).not.toHaveBeenCalled();
  });

  it('Abbrechen, neue Handler und Aufräumen', () => {
    const first = vi.fn();
    const second = vi.fn();
    const el = mount({ left: first });
    el.dispatchEvent(touch('touchstart', 300, 100));
    el.dispatchEvent(touch('touchmove', 200, 100));
    expect(el.style.transform).toBe('translateX(-100px)');
    el.dispatchEvent(new Event('touchcancel'));
    expect(el.style.transform).toBe('');

    vSwipe.updated!(el, { value: { left: second } } as never, null as never, null as never);
    swipe(el, 300, 150);
    expect(first).not.toHaveBeenCalled();
    expect(second).toHaveBeenCalledOnce();

    vSwipe.unmounted!(el, {} as never, null as never, null as never);
    swipe(el, 300, 150);
    expect(second).toHaveBeenCalledOnce();
  });
});
