import { describe, expect, it } from 'vitest';
import type { CostItemBase } from './budget';
import { summarize, withTotals } from './budget';
import { costTab, dueLabel, nextDueLine, paidPercent, settleWith, splitByOpen, standClass, standLabel } from './costView';
import { formatMoney } from './format';

const item = (over: Partial<CostItemBase> = {}): CostItemBase => ({
  id: 'i1', tripId: 't1', position: 0, category: 'ACTIVITY', title: 'Surfkurs', referenceType: null, referenceId: null,
  estimate: 230, actual: null, currency: 'EUR', exchangeRate: 1, bookedBy: null, payments: [], splitMode: 'EQUAL', shares: [], ...over,
});
const rate = (id: string, date: string, amount: number, paidOn: string | null = null) => ({ id, date, amount, paidOn, paidBy: paidOn && 'u-anna' });
const plain = (s: string) => s.replace(/\u00a0/g, ' ');
const today = '2026-12-23';

describe('Kostenseite: Reiter', () => {
  it('beginnt mit „Geplant“, während der Reise mit „Ausgaben“', () => {
    expect(costTab(undefined, false)).toBe('geplant');
    expect(costTab(undefined, true)).toBe('ausgaben');
  });
  it('folgt der Adresse und überspringt Unbekanntes', () => {
    expect(costTab('ausgleich', true)).toBe('ausgleich');
    expect(costTab('geplant', true)).toBe('geplant');
    expect(costTab('quatsch', false)).toBe('geplant');
    expect(costTab(['ausgaben'], false)).toBe('geplant');
  });
});

describe('Kostenseite: geplante Kosten', () => {
  it('stellt das Dringendste nach oben, Kosten ohne Termin ans Ende und Bezahltes extra', () => {
    const { open, paid } = splitByOpen(summarize([
      item({ id: 'ohne', position: 0 }),
      item({ id: 'spaet', position: 1, payments: [rate('a', '2027-03-01', 230)] }),
      item({ id: 'bezahlt', position: 2, payments: [rate('b', '2026-12-01', 230, '2026-12-01')] }),
      item({ id: 'bald', position: 3, payments: [rate('c', '2027-01-12', 230)] }),
    ]));
    expect(open.map((i) => i.id)).toEqual(['bald', 'spaet', 'ohne']);
    expect(paid.map((i) => i.id)).toEqual(['bezahlt']);
  });

  it('rechnet den bezahlten Anteil für den Balken', () => {
    expect(paidPercent({ paid: 568, open: 1638 })).toBe(26);
    expect(paidPercent({ paid: 0, open: 0 })).toBe(0);
    expect(paidPercent({ paid: 500, open: 0 })).toBe(100);
  });

  it('nennt die Fälligkeit, Überfälliges rot', () => {
    expect(plain(dueLabel('2027-01-12', today).text)).toBe('fällig am 12. Jan.');
    expect(plain(dueLabel(today, today).text)).toBe('heute fällig');
    expect(dueLabel(today, today).late).toBe(false);
    const late = dueLabel('2026-12-20', today);
    expect([plain(late.text), late.late]).toEqual(['überfällig seit 20. Dez.', true]);
  });

  it('zeigt den Betrag der Rate nur, wenn danach noch etwas offen bleibt', () => {
    const line = (over: Partial<CostItemBase>) => plain(nextDueLine(withTotals(item(over)), today, (n) => formatMoney(n)).text);
    expect(line({ estimate: 1500, payments: [rate('a', '2027-01-12', 300), rate('b', '2027-02-11', 1200)] })).toBe('300,00 € fällig am 12. Jan.');
    expect(line({ payments: [rate('a', '2026-12-10', 92, '2026-12-10'), rate('b', '2027-01-27', 138)] })).toBe('letzte Rate am 27. Jan.');
    expect(line({ payments: [rate('a', '2027-01-27', 230)] })).toBe('fällig am 27. Jan.');
    expect(line({ payments: [rate('a', '2026-12-10', 92, '2026-12-10'), rate('b', '2026-12-20', 138)] })).toBe('überfällig seit 20. Dez.');
    expect(line({ payments: [rate('a', '2026-12-20', 92), rate('b', '2027-01-27', 138)] })).toBe('92,00 € überfällig seit 20. Dez.');
    expect(line({})).toBe('Aktivitäten, noch ohne Termin');
  });
});

describe('Kostenseite: Ausgleich', () => {
  const names = (id: string) => ({ a: 'Anna', b: 'Ben', c: 'Clara' })[id] ?? '?';
  it('nennt, von wem Geld kommt oder an wen es geht', () => {
    expect(settleWith([{ from: 'c', to: 'a', amount: 5 }, { from: 'b', to: 'a', amount: 5 }], 'a', names)).toBe('von Clara und Ben');
    expect(settleWith([{ from: 'a', to: 'b', amount: 5 }], 'a', names)).toBe('an Ben');
    expect(settleWith([{ from: 'c', to: 'b', amount: 5 }], 'a', names)).toBe('');
  });
  it('benennt den eigenen Stand und färbt ihn', () => {
    expect([standLabel(5), standClass(5)]).toEqual(['Du bekommst zurück', 'text-success']);
    expect([standLabel(-5), standClass(-5)]).toEqual(['Du zahlst noch', 'text-danger']);
    expect([standLabel(0.001), standClass(-0.001)]).toEqual(['Alles ausgeglichen', '']);
  });
});
