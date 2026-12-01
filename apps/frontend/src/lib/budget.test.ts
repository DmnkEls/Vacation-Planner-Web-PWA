import { describe, expect, it } from 'vitest';
import {
  emptyForm, formOf, inTripCurrency, markNextPaymentPaid, markPaymentPaid, openPayments, summarize, toInput, withTotals, type CostItemBase,
} from './budget';

const base = (over: Partial<CostItemBase> = {}): CostItemBase => ({
  id: 'i1', tripId: 't1', position: 0, category: 'OTHER', title: 'Ferienhaus', referenceType: null, referenceId: null,
  estimate: 1000, actual: null, currency: 'EUR', exchangeRate: 1, bookedBy: null,
  payments: [
    { id: 'p1', date: '2027-02-01', amount: 300, paidOn: null, paidBy: null },
    { id: 'p2', date: '2027-04-01', amount: 700, paidOn: null, paidBy: null },
  ],
  ...over,
});

describe('Kosten je Buchung: Summen', () => {
  it('rechnet Beträge mit Kurs auf Cent in die Reiserwährung', () => {
    expect(inTripCurrency(150, 0.92)).toBe(138);
    expect(inTripCurrency(19.99, 0.923)).toBe(18.45);
  });

  it('fasst eine Position zusammen: geleistet, offen und die nächste fällige Zahlung', () => {
    const item = withTotals(base({ payments: [
      { id: 'p1', date: '2027-02-01', amount: 300, paidOn: '2027-01-30', paidBy: 'u-anna' },
      { id: 'p2', date: '2027-04-01', amount: 500, paidOn: null, paidBy: null },
      { id: 'p3', date: '2027-04-01', amount: 200, paidOn: null, paidBy: null },
    ] }));
    expect(item).toMatchObject({ totalInTripCurrency: 1000, paidInTripCurrency: 300, openInTripCurrency: 700, nextDueDate: '2027-04-01', nextDueAmountInTripCurrency: 700 });
  });

  it('der Ist-Betrag löst die Schätzung ab und „offen“ wird nie negativ', () => {
    const item = withTotals(base({ actual: 900, bookedBy: 'u-anna', payments: [
      { id: 'p1', date: '2027-02-01', amount: 950, paidOn: '2027-01-30', paidBy: 'u-anna' },
      { id: 'p2', date: '2027-04-01', amount: 700, paidOn: null, paidBy: null },
    ] }));
    expect(item.actualInTripCurrency).toBe(900);
    expect(item.estimateInTripCurrency).toBe(1000);
    expect(item.totalInTripCurrency).toBe(900);
    expect(item.paidInTripCurrency).toBe(950);
    expect(item.openInTripCurrency).toBe(0);
    expect(item.nextDueDate).toBe('2027-04-01');
    expect(item.nextDueAmountInTripCurrency).toBe(700);
  });

  it('summiert Zahlungen in Fremdwährung, bevor einmal umgerechnet wird', () => {
    // 10,06 USD × 0,9 = 9,054 → einzeln gerundet 9,05 + 9,05 = 18,10; 20,12 USD × 0,9 = 18,108 → 18,11.
    // Einzeln umgerechnet bliebe bei vollständig bezahlter Position 0,01 offen (Review zu PR #52).
    const zahlungen = [
      { id: 'p1', date: '2027-02-01', amount: 10.06, paidOn: '2027-01-30', paidBy: 'u-anna' },
      { id: 'p2', date: '2027-02-08', amount: 10.06, paidOn: '2027-01-30', paidBy: 'u-anna' },
    ];
    const bezahlt = withTotals(base({ estimate: 20.12, currency: 'USD', exchangeRate: 0.9, payments: zahlungen }));
    expect(bezahlt.paidInTripCurrency).toBe(18.11);
    expect(bezahlt.openInTripCurrency).toBe(0);
    const offen = withTotals(base({
      estimate: 20.12, currency: 'USD', exchangeRate: 0.9,
      payments: zahlungen.map((p) => ({ ...p, date: '2027-02-01', paidOn: null, paidBy: null })),
    }));
    expect(offen.nextDueAmountInTripCurrency).toBe(18.11);
  });

  it('summiert je Reise und Kategorie in Reiserwährung, ohne Cent-Fehler zu häufen', () => {
    const budget = summarize([
      base({ id: 'b', position: 1, category: 'ACTIVITY', estimate: 0.1, payments: [] }),
      base({ id: 'a', position: 0, category: 'TRANSPORT', estimate: 0.2, payments: [] }),
      base({ id: 'c', position: 2, category: 'ACTIVITY', estimate: 0.1, payments: [] }),
    ]);
    expect(budget.items.map((i) => i.id)).toEqual(['a', 'b', 'c']);
    expect(budget.total.estimated).toBe(0.4);
    expect(budget.categories.map((c) => [c.category, c.total])).toEqual([['TRANSPORT', 0.2], ['ACTIVITY', 0.2]]);
  });
});

describe('Kosten je Buchung: Formular', () => {
  const form = (over: Partial<ReturnType<typeof emptyForm>> = {}) => ({ ...emptyForm('EUR', '2027-01-05'), title: 'Ferienhaus', estimate: '1000', ...over });

  it('ergänzt Währung und Kurs aus der Reise und nimmt „12,50“ als Betrag', () => {
    const result = toInput(form({ estimate: '12,50', payments: [{ date: '2027-02-01', amount: '12,50', paid: true, paidOn: '2027-01-05', paidBy: 'u-anna' }] }), 'EUR');
    expect(result.error).toBeUndefined();
    expect(result.input).toEqual({
      category: 'ACCOMMODATION', title: 'Ferienhaus', referenceType: null, referenceId: null, estimate: 12.5, actual: null,
      currency: 'EUR', exchangeRate: 1, bookedBy: null,
      payments: [{ id: undefined, date: '2027-02-01', amount: 12.5, paidOn: '2027-01-05', paidBy: 'u-anna' }],
    });
  });

  it('lehnt Fremdwährung ohne Kurs, Abweichungen vom Kurs 1 und keine ISO-Codes ab', () => {
    expect(toInput(form({ currency: 'usd' }), 'EUR').error).toBe('Für einen Betrag in USD fehlt der Kurs: 1 USD = ? EUR.');
    expect(toInput(form({ currency: 'US' }), 'EUR').error).toBe('Währung als ISO-4217-Code angeben, z. B. EUR.');
    expect(toInput(form({ currency: 'USD', exchangeRate: '0,92' }), 'EUR').error).toBeUndefined();
    expect(toInput(form({ exchangeRate: '2' }), 'EUR').error).toBe('Ein Betrag in Reiserwährung hat den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
    expect(toInput(form({ currency: 'USD', exchangeRate: '0' }), 'EUR').error).toBe('Für einen Betrag in USD fehlt der Kurs: 1 USD = ? EUR.');
  });

  it('verlangt einen Betrag und „gebucht von“ nur an gebuchten Positionen', () => {
    expect(toInput(form({ title: '  ' }), 'EUR').error).toBe('Der Titel fehlt.');
    expect(toInput(form({ estimate: '0' }), 'EUR').error).toBe('Der geschätzte Betrag muss größer als 0 sein.');
    expect(toInput(form({ estimate: '' }), 'EUR').error).toBe('Die Position braucht einen geschätzten oder einen gebuchten Betrag.');
    expect(toInput(form({ bookedBy: 'u-anna' }), 'EUR').error).toBe('„Gebucht von“ gehört zu einer gebuchten Position mit Ist-Betrag.');
  });

  it('Zahlungen brauchen Datum, Betrag und beim Bezahlt-Sein „bezahlt von“', () => {
    const payment = { date: '2027-02-01', amount: '300', paid: true, paidOn: '2027-01-05', paidBy: '' };
    expect(toInput(form({ payments: [payment] }), 'EUR').error).toBe('Wenn eine Zahlung als bezahlt markiert ist, fehlt „bezahlt von“.');
    expect(toInput(form({ payments: [{ ...payment, paidOn: '', paidBy: 'u-anna' }] }), 'EUR').error).toBe('Wenn eine Zahlung als bezahlt markiert ist, fehlt das Datum der Zahlung.');
    expect(toInput(form({ payments: [{ ...payment, paid: false, date: '' }] }), 'EUR').error).toBe('Eine Zahlung braucht ein Datum.');
    expect(toInput(form({ payments: [{ ...payment, paid: false, amount: '0' }] }), 'EUR').error).toBe('Der Betrag einer Zahlung muss größer als 0 sein.');
    expect(toInput(form({ payments: [{ ...payment, amount: '' }] }), 'EUR').error).toBe('Der Betrag einer Zahlung muss größer als 0 sein.');
    const tooMany = Array.from({ length: 21 }, () => ({ date: '2027-02-01', amount: '1', paid: false, paidOn: '', paidBy: '' }));
    expect(toInput(form({ payments: tooMany }), 'EUR').error).toBe('Höchstens 20 Zahlungen je Position.');
    // eine ganz leere Zeile ist keine Zahlung, eine offene kommt ohne „bezahlt“-Felder
    expect(toInput(form({ payments: [{ ...payment, paid: false, date: '', amount: '' }] }), 'EUR').input?.payments).toEqual([]);
    expect(toInput(form({ payments: [{ ...payment, paid: false, amount: '' }] }), 'EUR').input?.payments).toEqual([]);
    expect(toInput(form({ payments: [{ ...payment, paid: false }] }), 'EUR').input?.payments).toEqual([{ id: undefined, date: '2027-02-01', amount: 300, paidOn: null, paidBy: null }]);
  });

  it('formOf und toInput geben eine Position unverändert zurück', () => {
    const item = withTotals(base({ actual: 950, bookedBy: 'u-anna', currency: 'USD', exchangeRate: 0.92 }));
    const result = toInput(formOf(item), 'EUR');
    expect(result.error).toBeUndefined();
    expect(result.input).toMatchObject({ estimate: 1000, actual: 950, currency: 'USD', exchangeRate: 0.92, bookedBy: 'u-anna' });
  });
});

describe('Kosten je Buchung: Zahlungen und Fristen', () => {
  it('markiert die nächste offene Zahlung als geleistet und lässt die übrigen in Ruhe', () => {
    const item = withTotals(base({ payments: [
      { id: 'p1', date: '2027-02-01', amount: 300, paidOn: '2027-01-30', paidBy: 'u-anna' },
      { id: 'p2', date: '2027-06-01', amount: 200, paidOn: null, paidBy: null },
      { id: 'p3', date: '2027-04-01', amount: 500, paidOn: null, paidBy: null },
    ] }));
    const input = markNextPaymentPaid(item, '2027-03-30', 'u-ben')!;
    expect(input.payments).toEqual([
      { id: 'p1', date: '2027-02-01', amount: 300, paidOn: '2027-01-30', paidBy: 'u-anna' },
      { id: 'p2', date: '2027-06-01', amount: 200, paidOn: null, paidBy: null },
      { id: 'p3', date: '2027-04-01', amount: 500, paidOn: '2027-03-30', paidBy: 'u-ben' },
    ]);
    expect(markNextPaymentPaid(withTotals(base({ payments: [] })), '2027-03-30', 'u-ben')).toBeNull();
  });

  it('markiert eine bestimmte offene Zahlung und lässt bereits geleistete in Ruhe', () => {
    const item = withTotals(base());
    const input = markPaymentPaid(item, 'p2', '2027-03-30', 'u-ben')!;
    expect(input.payments.map((p) => p.paidOn)).toEqual([null, '2027-03-30']);
    expect(markPaymentPaid(item, 'p1', '2027-03-30', 'u-ben')!.payments[0].paidBy).toBe('u-ben');
    expect(markPaymentPaid(withTotals(base({ payments: [{ id: 'p1', date: '2027-02-01', amount: 300, paidOn: '2027-01-30', paidBy: 'u-anna' }] })), 'p1', '2027-03-30', 'u-ben')).toBeNull();
  });

  it('listet offene Zahlungen nach Fälligkeit, mit Betrag in Original und Reiserwährung und Ratennummer', () => {
    const budget = summarize([
      base({ id: 'a', payments: [
        { id: 'p1', date: '2027-05-01', amount: 50, paidOn: '2027-04-28', paidBy: 'u-anna' },
        { id: 'p2', date: '2027-06-01', amount: 100, paidOn: null, paidBy: null },
      ] }),
      base({ id: 'b', position: 1, title: 'Surfkurs', currency: 'USD', exchangeRate: 0.92, payments: [{ id: 'p9', date: '2027-01-10', amount: 150, paidOn: null, paidBy: null }] }),
    ]);
    expect(openPayments(budget)).toEqual([
      { paymentId: 'p9', itemId: 'b', title: 'Surfkurs', index: 1, count: 1, date: '2027-01-10', amount: 150, currency: 'USD', amountInTripCurrency: 138 },
      { paymentId: 'p2', itemId: 'a', title: 'Ferienhaus', index: 2, count: 2, date: '2027-06-01', amount: 100, currency: 'EUR', amountInTripCurrency: 100 },
    ]);
  });
});

describe('Kosten verteilen (#27): Anteile an einer Position', () => {
  const form = (over: Partial<ReturnType<typeof emptyForm>> = {}) => ({ ...emptyForm('EUR', '2027-01-05'), title: 'Ferienhaus', estimate: '300', ...over });
  const shares = (weights: Record<string, string>) => ({ ...form({ splitMode: 'SHARES' }), weights });

  it('nimmt Anteile als Verhältnis auf und lässt leere Zeilen weg', () => {
    const input = toInput(shares({ 'u-anna': '2', 'u-ben': ' 1 ', 'u-clara': '' }), 'EUR').input!;
    expect(input.splitMode).toBe('SHARES');
    expect(input.shares).toEqual([{ userId: 'u-anna', weight: 2 }, { userId: 'u-ben', weight: 1 }]);
    // gleichmäßig: ohne Anteile
    // gleichmäßig: ohne Felder – der Server nimmt dann EQUAL
    expect(toInput(form(), 'EUR').input).not.toHaveProperty('splitMode');
  });

  it('verlangt mindestens einen Anteil und ganze Zahlen von 1 bis 1000', () => {
    expect(toInput(shares({ 'u-anna': '' }), 'EUR').error).toBe('Bei Anteilen braucht mindestens ein Teilnehmer einen Anteil.');
    for (const bad of ['0', '-1', '1,5', '1001', 'abc']) {
      expect(toInput(shares({ 'u-anna': bad }), 'EUR').error).toBe('Anteile sind ganze Zahlen von 1 bis 1000.');
    }
    expect(toInput(shares({ 'u-anna': '1000', 'u-ben': '1' }), 'EUR').error).toBeUndefined();
  });

  it('formOf füllt die Anteile zurück ins Formular; „bezahlt bleibt bezahlt“ lässt die Verteilung in Ruhe', () => {
    const item = withTotals(base({ splitMode: 'SHARES', shares: [{ userId: 'u-anna', weight: 3 }] }));
    const back = formOf(item);
    expect(back.splitMode).toBe('SHARES');
    expect(back.weights).toEqual({ 'u-anna': '3' });
    expect(toInput(back, 'EUR').input).toMatchObject({ splitMode: 'SHARES', shares: [{ userId: 'u-anna', weight: 3 }] });
    const marked = markNextPaymentPaid(item, '2027-01-08', 'u-ben')!;
    expect(marked).toMatchObject({ splitMode: 'SHARES', shares: [{ userId: 'u-anna', weight: 3 }] });
  });
});
