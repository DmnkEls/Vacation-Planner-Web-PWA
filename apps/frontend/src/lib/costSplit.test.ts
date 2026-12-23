import { describe, expect, it } from 'vitest';
import type { CostItemDto, ExpenseDto } from '../api/client';
import { withTotals, type CostItemBase } from './budget';
import { allocate, costSplitOf, differenceLabel, planTransfers, splitLabel, splitPreview, weightsOf } from './costSplit';

const ANNA = 'u-anna';
const BEN = 'u-ben';
const CARLA = 'u-clara';
const DANIEL = 'u-daniel';

const item = (over: Partial<CostItemBase> = {}): CostItemDto => withTotals({
  id: 'i1', tripId: 't1', position: 0, category: 'ACCOMMODATION', title: 'Hotel', referenceType: null, referenceId: null,
  estimate: 1200, actual: null, currency: 'EUR', exchangeRate: 1, bookedBy: null, splitMode: 'EQUAL', shares: [],
  payments: [],
  ...over,
});
const paid = (id: string, amount: number, paidBy: string, date = '2027-02-01') => ({ id, date, amount, paidOn: date, paidBy });
const expense = (payerId: string, amount: number, participants: string[]): ExpenseDto =>
  ({ id: `e-${payerId}-${amount}`, payerId, amount, description: null, date: '2027-02-01', participants });
const sum = (values: number[]) => Math.round(values.reduce((s, v) => s + v, 0) * 100) / 100;

describe('Kosten verteilen: Aufteilung auf Cent', () => {
  it('verteilt nach Gewichten ohne einen Cent zu verlieren – auch negativ und mit Gewicht 0', () => {
    expect(allocate(60000, [1, 1, 1])).toEqual([20000, 20000, 20000]);
    expect(allocate(10000, [2, 1, 1])).toEqual([5000, 2500, 2500]);
    expect(allocate(100, [1, 1, 1])).toEqual([34, 33, 33]);
    expect(allocate(-100, [1, 1, 1])).toEqual([-33, -33, -34]);
    expect(allocate(100, [0, 1, 1])).toEqual([0, 50, 50]);
    expect(allocate(100, [0, 0])).toEqual([0, 0]);
  });

  it('liest die Anteile einer Position in Teilnehmer-Reihenfolge; ohne Anteile trägt jeder 1', () => {
    const shares = [{ userId: ANNA, weight: 2 }, { userId: BEN, weight: 1 }];
    expect(weightsOf({ splitMode: 'SHARES', shares }, [ANNA, BEN, CARLA])).toEqual([2, 1, 0]);
    expect(weightsOf({ splitMode: 'EQUAL', shares }, [ANNA, BEN, CARLA])).toEqual([1, 1, 1]);
    // alle mit Anteil haben die Reise verlassen: die Übrigen teilen gleich
    expect(weightsOf({ splitMode: 'SHARES', shares: [{ userId: DANIEL, weight: 3 }] }, [ANNA, BEN])).toEqual([1, 1]);
    expect(splitLabel({ splitMode: 'EQUAL', shares }, [ANNA, BEN, CARLA])).toBe('gleichmäßig');
    expect(splitLabel({ splitMode: 'SHARES', shares }, [ANNA, BEN, CARLA])).toBe('Anteile 2 : 1 : 0');
  });
});

describe('Kosten verteilen: wer trägt was', () => {
  it('gleichmäßig: Soll, gezahlt, offen und Differenz je Person – die Differenzen ergeben zusammen null', () => {
    const result = costSplitOf({
      items: [item({ payments: [paid('p1', 600, ANNA), { id: 'p2', date: '2027-03-01', amount: 600, paidOn: null, paidBy: null }] })],
      expenses: [], participants: [ANNA, BEN, CARLA], today: '2026-11-29',
    });
    const [anna, ben, carla] = result.persons;
    expect(anna).toMatchObject({ share: 400, paid: 600, open: 200, difference: 400, savingsTarget: 200, savingsRate: null });
    expect(ben).toMatchObject({ share: 400, paid: 0, open: 200, difference: -200, savingsTarget: 400 });
    expect(carla).toMatchObject({ share: 400, paid: 0, open: 200, difference: -200, savingsTarget: 400 });
    expect(sum(result.persons.map((p) => p.difference))).toBe(0);
    expect(result.transfers).toEqual([
      { from: BEN, to: ANNA, amount: 200 }, { from: CARLA, to: ANNA, amount: 200 },
    ]);
  });

  it('Anteile an einer Position zählen 2 : 1 : 1, auch in Fremdwährung mit Kurs', () => {
    const result = costSplitOf({
      items: [item({
        estimate: 250, currency: 'USD', exchangeRate: 0.92,
        shares: [{ userId: ANNA, weight: 2 }, { userId: BEN, weight: 1 }], splitMode: 'SHARES',
        payments: [paid('p1', 100, BEN)],
      })],
      expenses: [], participants: [ANNA, BEN, CARLA], today: '2026-11-29',
    });
    // 230,00 € in Reiserwährung: 153,34 / 76,66 / 0; gezahlt 92,00 € von Ben
    expect(result.persons.map((p) => p.share)).toEqual([153.34, 76.66, 0]);
    expect(result.persons.map((p) => p.difference)).toEqual([-61.34, 61.34, 0]);
    expect(sum(result.persons.map((p) => p.difference))).toBe(0);
    expect(result.transfers).toEqual([{ from: ANNA, to: BEN, amount: 61.34 }]);
  });

  it('Ausgaben zählen mit: gleichmäßig unter den Beteiligten, der Zahler hat das Geld beigesteuert', () => {
    const result = costSplitOf({
      items: [], expenses: [expense(BEN, 90, [ANNA, BEN, CARLA]), expense(ANNA, 60, [ANNA, BEN, CARLA])],
      participants: [ANNA, BEN, CARLA], today: '2026-11-29',
    });
    expect(result.persons.map((p) => [p.share, p.paid, p.open, p.difference])).toEqual([
      [50, 60, 0, 10], [50, 90, 0, 40], [50, 0, 0, -50],
    ]);
    expect(result.transfers).toEqual([{ from: CARLA, to: BEN, amount: 40 }, { from: CARLA, to: ANNA, amount: 10 }]);
  });

  it('beide Quellen landen in einer Ausgleichsliste, die auf den Cent stimmt', () => {
    const result = costSplitOf({
      items: [item({ estimate: 300, payments: [paid('p1', 300, ANNA)] })],
      expenses: [expense(BEN, 90, [ANNA, BEN, CARLA]), expense(ANNA, 60, [ANNA, BEN, CARLA])],
      participants: [ANNA, BEN, CARLA], today: '2026-11-29',
    });
    expect(result.persons.map((p) => p.difference)).toEqual([210, -60, -150]);
    expect(result.transfers).toEqual([{ from: CARLA, to: ANNA, amount: 150 }, { from: BEN, to: ANNA, amount: 60 }]);
    expect(sum(result.transfers.map((t) => t.amount))).toBe(210);
  });

  it('ein Zahler außerhalb der Teilnehmerliste steht am Ende und bekommt sein Geld zurück', () => {
    const result = costSplitOf({
      items: [], expenses: [expense(DANIEL, 100, [ANNA, BEN])], participants: [ANNA, BEN], today: '2026-11-29',
    });
    expect(result.persons.map((p) => p.userId)).toEqual([ANNA, BEN, DANIEL]);
    expect(result.persons.map((p) => p.difference)).toEqual([-50, -50, 100]);
    expect(result.transfers).toEqual([{ from: ANNA, to: DANIEL, amount: 50 }, { from: BEN, to: DANIEL, amount: 50 }]);
  });

  it('der Sparvorschlag teilt, was eine Person noch aufbringen muss, auf die Monate bis zur Frist', () => {
    const base = { items: [item()], expenses: [] as ExpenseDto[], participants: [ANNA, BEN], today: '2026-11-29' };
    // 1200 gleichmäßig = 600 je, nichts bezahlt: 600 in fünf Monaten (Dez bis Apr) = 120 je Monat
    const plan = costSplitOf({ ...base, savingsDeadline: '2027-04-01' });
    expect(plan.persons.map((p) => [p.savingsTarget, p.savingsRate])).toEqual([[600, 120], [600, 120]]);
    expect(plan.persons[0].savingsDeadline).toBe('2027-04-01');
    // ohne Frist kein Vorschlag; abgelaufene Frist: der ganze Rest
    expect(costSplitOf(base).persons[0].savingsRate).toBeNull();
    expect(costSplitOf({ ...base, savingsDeadline: '2026-10-01' }).persons[0].savingsRate).toBe(600);
    // alles bezahlt von Anna: sie muss nichts mehr sparen, Ben schuldet ihr seinen Anteil
    const done = costSplitOf({ ...base, savingsDeadline: '2027-04-01', items: [item({ payments: [paid('p1', 1200, ANNA)] })] });
    expect(done.persons.map((p) => [p.open, p.savingsTarget, p.savingsRate])).toEqual([[0, 0, 0], [0, 600, 120]]);
  });

  it('benennt die Differenz als Satzteil', () => {
    expect(differenceLabel(12.5)).toBe('bekommt zurück');
    expect(differenceLabel(-12.5)).toBe('zahlt ein');
    expect(differenceLabel(0)).toBe('ausgeglichen');
    expect([differenceLabel(12.5, true), differenceLabel(-12.5, true)]).toEqual(['bekommst zurück', 'zahlst ein']);
  });
});

describe('Kosten verteilen: Ausgleichsliste', () => {
  it('gleicht in Cent mit möglichst wenigen Überweisungen aus: größter Schuldner an größten Gläubiger, Gleichstand nach Id', () => {
    expect(planTransfers(new Map([[ANNA, -15000], [BEN, -6000], [CARLA, 21000]]))).toEqual([
      { from: ANNA, to: CARLA, amount: 150 }, { from: BEN, to: CARLA, amount: 60 },
    ]);
    expect(planTransfers(new Map([[BEN, -3000], [CARLA, -3000], [ANNA, 6000]]))).toEqual([
      { from: BEN, to: ANNA, amount: 30 }, { from: CARLA, to: ANNA, amount: 30 },
    ]);
    expect(planTransfers(new Map([[ANNA, 0], [BEN, 0]]))).toEqual([]);
  });
});

describe('Kosten verteilen: Vorschau im Formular', () => {
  it('zeigt, was bei den aktuellen Eingaben auf jeden Teilnehmer entfällt', () => {
    const form = {
      category: 'OTHER' as const, title: 'Zimmer', estimate: '300', actual: '', bookedBy: '', currency: 'EUR', exchangeRate: '',
      payments: [], splitMode: 'SHARES' as const, weights: { [ANNA]: '2', [BEN]: '1', [CARLA]: '' },
    };
    expect(splitPreview(form, [ANNA, BEN, CARLA])).toEqual(new Map([[ANNA, 200], [BEN, 100], [CARLA, 0]]));
    // der gebuchte Betrag zählt vor der Schätzung; gleichmäßig teilt alle
    expect(splitPreview({ ...form, actual: '90' }, [ANNA, BEN, CARLA])).toEqual(new Map([[ANNA, 60], [BEN, 30], [CARLA, 0]]));
    expect(splitPreview({ ...form, splitMode: 'EQUAL' }, [ANNA, BEN, CARLA])).toEqual(new Map([[ANNA, 100], [BEN, 100], [CARLA, 100]]));
    // ohne Betrag oder ohne jeden Anteil gibt es nichts zu zeigen
    expect(splitPreview({ ...form, estimate: '' }, [ANNA, BEN]).size).toBe(0);
    expect(splitPreview({ ...form, weights: { [ANNA]: 'abc' } }, [ANNA, BEN]).size).toBe(0);
  });
});
