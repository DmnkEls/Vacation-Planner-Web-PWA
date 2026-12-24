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
  it('merkt sich an <html>, ob die Seite ganz auf den Bildschirm passt', () => {
    screenHeight(800);
    const page = vi.spyOn(document.documentElement, 'scrollHeight', 'get').mockReturnValue(800);
    mount(() => { useFitsScreen(); return () => h('div'); });
    const { classList } = document.documentElement;
    expect(classList.contains('fits')).toBe(true);
    page.mockReturnValue(801);
    window.dispatchEvent(new Event('resize'));
    expect(classList.contains('fits')).toBe(false);
  });
});
