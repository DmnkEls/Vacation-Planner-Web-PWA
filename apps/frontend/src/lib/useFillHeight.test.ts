// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, ref, type App } from 'vue';
import { useFillHeight } from './useFillHeight';
import { useFitsScreen } from './useFitsScreen';

let app: App | null = null;
afterEach(() => { app?.unmount(); app = null; document.body.innerHTML = ''; document.documentElement.className = ''; vi.restoreAllMocks(); });
const mount = (setup: () => () => ReturnType<typeof h>) => {
  const host = document.createElement('div');
  document.body.append(host);
  app = createApp({ setup });
  app.mount(host);
};
const screenHeight = (px: number) => vi.spyOn(window, 'innerHeight', 'get').mockReturnValue(px);

describe('useFillHeight', () => {
  it('füllt den Platz bis zum unteren Rand des Inhalts, im Vollbild den ganzen Bildschirm, nie unter `min`', async () => {
    const full = ref(false);
    const onChange = vi.fn();
    const height = screenHeight(800);
    vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({ top: 150 } as DOMRect);
    mount(() => {
      const el = ref<HTMLElement | null>(null);
      useFillHeight(el, { min: 260, full, onChange });
      return () => h('main', { style: 'padding-bottom: 100px' }, h('div', { ref: el, id: 'box' }));
    });
    const box = document.getElementById('box')!;
    expect(box.style.height).toBe('550px');
    expect(onChange).toHaveBeenCalledTimes(1);
    full.value = true;
    await nextTick();
    await nextTick();
    expect(box.style.height).toBe('800px');
    full.value = false;
    height.mockReturnValue(400); // quer gehaltenes Handy
    window.dispatchEvent(new Event('resize'));
    expect(box.style.height).toBe('260px');
  });
});

describe('useFitsScreen', () => {
  const { classList } = document.documentElement;
  const start = (content: number) => {
    screenHeight(800);
    const page = vi.spyOn(document.body, 'scrollHeight', 'get').mockReturnValue(content);
    mount(() => { useFitsScreen(); return () => h('div'); });
    return page;
  };

  it('merkt sich an <html>, ob der Inhalt ganz auf den Bildschirm passt', () => {
    const page = start(800);
    expect(classList.contains('fits')).toBe(true);
    page.mockReturnValue(801);
    window.dispatchEvent(new Event('resize'));
    expect(classList.contains('fits')).toBe(false);
  });

  it('gibt die Seite frei, solange die Tastatur offen oder die Seite vergrößert ist', () => {
    const view = Object.assign(new EventTarget(), { height: 800, scale: 1 });
    vi.stubGlobal('visualViewport', view);
    start(300);
    const after = (change: Partial<{ height: number; scale: number }>) => {
      Object.assign(view, { height: 800, scale: 1 }, change);
      view.dispatchEvent(new Event('resize'));
      return classList.contains('fits');
    };
    expect(after({})).toBe(true);
    expect(after({ height: 480 })).toBe(false);
    expect(after({ height: 400, scale: 2 })).toBe(false);
    expect(after({})).toBe(true);
    vi.unstubAllGlobals();
  });
});

describe('Höhe der Seite', () => {
  it('hängt nirgends an einer Bildschirmhöhe: 100dvh ist in der installierten App auf manchen Handys 56 px zu groß', () => {
    const sources = import.meta.glob(['../**/*.{vue,css}', '../../index.html'], { query: '?raw', import: 'default', eager: true }) as Record<string, string>;
    expect(Object.keys(sources).length).toBeGreaterThan(50);
    const found = Object.entries(sources).filter(([, text]) => /min-h-(screen|[dsl]vh)|min-height:\s*100[dsl]?vh|(?<![\w-])h-(screen|[dsl]vh)/.test(text)).map(([file]) => file);
    expect(found).toEqual([]);
  });
});
