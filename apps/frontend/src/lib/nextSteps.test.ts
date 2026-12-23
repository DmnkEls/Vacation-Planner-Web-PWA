// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { bookingImport, budget, costItem, review, stay, stayDates, trip } from '../test/fixtures';
import { MIGRATED_TITLE } from './budget';
import { nextSteps, stayMissing, type StepFacts } from './nextSteps';

const today = '2026-12-23';
const facts = (over: Partial<StepFacts> = {}): StepFacts => ({ trip: trip(), today, budget: null, stays: [], checking: [], reviews: [], ...over });
const plain = (s: string) => s.replace(/\s/g, ' ');
const titles = (f: StepFacts) => nextSteps(f).map((s) => plain(s.title));

describe('Als Nächstes', () => {
  it('nennt das Dringendste zuerst: Überfälliges, Prüfen, Entscheiden, Bezahlen, Bestätigen', () => {
    const f = facts({
      budget: budget(costItem({ payments: [
        { id: 'p2', date: '2027-01-12', amount: 100, paidOn: null, paidBy: null },
        { id: 'p1', date: '2026-12-20', amount: 200, paidOn: null, paidBy: null },
      ] })),
      stays: [stay({ status: 'FAVORITE' }), stay({ id: 's2', name: 'Vila Sol' })],
      checking: [bookingImport()],
      reviews: [review()],
    });
    expect(nextSteps(f).map((s) => s.kind)).toEqual(['pay', 'check', 'decide', 'pay', 'confirm']);
    expect(titles(f)).toEqual([
      '200,00 € für Surfkurs', 'Reiseplan.pdf prüfen', 'Unterkunft auswählen', '100,00 € für Surfkurs', 'Flug LH 1172 FRA → LIS am 25.02.',
    ]);
    const [late, check, decide, open] = nextSteps(f);
    expect(late).toMatchObject({ late: true, sub: 'War am 20. Dez. fällig, vor 3 Tagen', to: '/trips/t1/costs?ansicht=geplant' });
    expect(check).toMatchObject({ sub: '2 Flüge erkannt, noch nicht eingetragen', to: '/import/imp-1' });
    expect(decide).toMatchObject({ sub: '2 Optionen, Casa da Praia ist Favorit', to: '/trips/t1/accommodation' });
    expect(open).toMatchObject({ late: false, sub: 'Fällig am 12. Jan., in 20 Tagen' });
  });

  it('nennt den Veranstalter, die Fälligkeit heute und bei Fremdwährung den Originalbetrag', () => {
    const pay = (over: Parameters<typeof costItem>[0]) => nextSteps(facts({ budget: budget(costItem(over)) }))[0];
    expect(plain(pay({ title: MIGRATED_TITLE }).title)).toBe('300,00 € an den Veranstalter');
    expect(pay({ payments: [{ id: 'p1', date: today, amount: 300, paidOn: null, paidBy: null }] })).toMatchObject({ late: false, sub: 'Heute fällig' });
    const usd = pay({ currency: 'USD', exchangeRate: 0.92, actual: 150, payments: [{ id: 'p1', date: '2027-01-27', amount: 150, paidOn: null, paidBy: null }] });
    expect(plain(usd.title)).toBe('138,00 € für Surfkurs');
    expect(plain(usd.sub)).toBe('Fällig am 27. Jan., in 35 Tagen · 150,00 $');
  });

  it('bleibt bei archivierten Reisen und ohne offene Punkte leer', () => {
    expect(nextSteps(facts())).toEqual([]);
    expect(nextSteps(facts({ trip: trip({ status: 'ARCHIVED' }), checking: [bookingImport()], budget: budget(costItem()) }))).toEqual([]);
  });

  it('fragt nach der Unterkunft, solange die gebuchten nicht alle Nächte abdecken', () => {
    const t = trip({ startDate: '2027-02-25', endDate: '2027-02-28' }); // drei Nächte
    const option = stay();
    const booked = (from: string | null, to: string | null) => stay({ id: `b-${from}`, status: 'BOOKED', stay: stayDates(from, to) });
    expect(stayMissing(t, [option], today)).toBe(true);
    expect(stayMissing(t, [option, booked('2027-02-25', '2027-02-27')], today)).toBe(true);
    expect(stayMissing(t, [option, booked('2027-02-25', '2027-02-27'), booked('2027-02-27', '2027-02-28')], today)).toBe(false);
    expect(stayMissing(t, [option, booked(null, null)], today)).toBe(false); // ohne Daten gilt die Buchung für alles
    expect(stayMissing(t, [booked('2027-02-25', '2027-02-26')], today)).toBe(false); // nichts zur Auswahl
    expect(stayMissing(t, [stay({ status: 'REJECTED' })], today)).toBe(false);
    expect(stayMissing(t, [option], '2027-03-01')).toBe(false); // Reise vorbei
    expect(stayMissing(trip({ startDate: undefined, endDate: undefined }), [option], today)).toBe(true);
  });
});
