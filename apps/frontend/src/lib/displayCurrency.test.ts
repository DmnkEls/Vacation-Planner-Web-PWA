import { beforeEach, describe, expect, it, vi } from 'vitest';

const exchangeRate = vi.fn();
vi.mock('../api/client', () => {
  const store = new Map<string, string>();
  return {
    api: { exchangeRate: (...a: unknown[]) => exchangeRate(...a) },
    kv: { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v) },
  };
});
const mod = await import('./displayCurrency');

describe('Anzeigewährung (#110)', () => {
  beforeEach(() => {
    exchangeRate.mockReset();
    mod.displayCurrency.value = 'EUR';
  });

  it('zeigt bei fremder Reisewährung den Gegenwert', async () => {
    exchangeRate.mockResolvedValue({ from: 'JPY', to: 'EUR', rate: 0.00625, date: '2026-12-05', source: 'EZB' });
    expect(mod.moneyWithDisplay(128000, 'JPY')).toMatch(/^128\.000\s?¥$/); // noch kein Kurs
    await mod.ensureRate('JPY');
    await mod.ensureRate('JPY');
    expect(exchangeRate).toHaveBeenCalledTimes(1);
    expect(mod.moneyWithDisplay(128000, 'JPY')).toMatch(/^128\.000\s?¥ \(≈ 800,00\s?€\)$/);
  });

  it('nichts umrechnen bei gleicher Währung oder ausgeschalteter Anzeige', async () => {
    expect(mod.moneyWithDisplay(50, 'EUR')).toMatch(/^50,00\s?€$/);
    mod.displayCurrency.value = '';
    await mod.ensureRate('USD');
    expect(exchangeRate).not.toHaveBeenCalled();
    expect(mod.converted(10, 'USD')).toBeNull();
  });

  it('ohne Kurs bleibt es beim Betrag und es wird später erneut gefragt', async () => {
    exchangeRate.mockRejectedValueOnce(new Error('503'));
    await mod.ensureRate('THB');
    expect(mod.moneyWithDisplay(100, 'THB')).not.toContain('≈');
    exchangeRate.mockResolvedValueOnce({ from: 'THB', to: 'EUR', rate: 0.0274, date: '2026-12-05', source: 'EZB' });
    await mod.ensureRate('THB');
    expect(mod.moneyWithDisplay(100, 'THB')).toContain('≈ 2,74');
  });
});
