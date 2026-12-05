// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, ref, type App } from 'vue';

const exchangeRate = vi.fn();
vi.mock('../api/client', () => ({ api: { exchangeRate: (...a: unknown[]) => exchangeRate(...a) } }));
const { default: RateSuggestion } = await import('./RateSuggestion.vue');

const mounted: App[] = [];
const flush = async () => { for (let i = 0; i < 4; i++) { await Promise.resolve(); await nextTick(); } };

function mount(from: string, to: string) {
  const host = document.createElement('div');
  const fromRef = ref(from);
  const applied: string[] = [];
  const app = createApp({
    render: () => h(RateSuggestion, { from: fromRef.value, to, onApply: (v: string) => applied.push(v) }),
  });
  app.mount(host);
  mounted.push(app);
  return { host, fromRef, applied };
}

afterEach(() => { mounted.splice(0).forEach((a) => a.unmount()); exchangeRate.mockReset(); });

describe('RateSuggestion', () => {
  it('zeigt den Tageskurs und übernimmt ihn erst auf Tipp', async () => {
    exchangeRate.mockResolvedValue({ from: 'JPY', to: 'EUR', rate: 0.00625, date: '2026-12-04', source: 'EZB' });
    const { host, applied } = mount('jpy', 'EUR');
    await flush();
    expect(exchangeRate).toHaveBeenCalledWith('JPY', 'EUR');
    expect(host.textContent).toContain('Tageskurs der EZB vom 4.12.2026: 1 JPY = 0,00625 EUR');
    expect(applied).toEqual([]);
    host.querySelector('button')!.click();
    expect(applied).toEqual(['0,00625']);
  });

  it('fragt bei gleicher Währung nicht und zeigt nichts', async () => {
    const { host } = mount('EUR', 'EUR');
    await flush();
    expect(exchangeRate).not.toHaveBeenCalled();
    expect(host.textContent).toBe('');
  });

  it('nennt ohne Kurs den Weg von Hand', async () => {
    exchangeRate.mockRejectedValue(new Error('503'));
    const { host } = mount('THB', 'EUR');
    await flush();
    expect(host.textContent).toContain('Kein Tageskurs verfügbar');
    expect(host.querySelector('button')).toBeNull();
  });

  it('zeigt nach einem Währungswechsel nur den neuen Kurs', async () => {
    let resolveOld: (v: unknown) => void = () => {};
    exchangeRate
      .mockImplementationOnce(() => new Promise((r) => { resolveOld = r; }))
      .mockResolvedValueOnce({ from: 'USD', to: 'EUR', rate: 0.952381, date: '2026-12-04', source: 'EZB' });
    const { host, fromRef } = mount('JPY', 'EUR');
    fromRef.value = 'USD';
    await flush();
    resolveOld({ from: 'JPY', to: 'EUR', rate: 0.00625, date: '2026-12-04', source: 'EZB' });
    await flush();
    expect(host.textContent).toContain('1 USD = 0,95238 EUR');
  });
});
