import { describe, expect, it } from 'vitest';
import type { ActivityDto } from '../api/client';
import { formatDate, formatMoney } from './format';
import { activitiesOn, checkedActivity, costLabel, dayTabs, initialDay, leavingDaysLabel, leavingPeriod, movedOrder, outsidePeriod, planLine, timeLabel, tripDays, type ActivityForm } from './activities';

// Dasselbe Beispiel wie TripsFlowIT (activitiesArePlannedSortedAndRemovedPerDay): 4.500 NOK zu 0,085 sind
// 382,50 EUR. Frontend und Backend müssen denselben Betrag in Reiserwährung zeigen.

const activity = (over: Partial<ActivityDto> = {}): ActivityDto => ({
  id: 'a1', tripId: 't1', date: '2026-08-03', startTime: null, title: 'Altstadt bummeln', category: 'SIGHTSEEING',
  placeName: 'Bergen', latitude: 60.39, longitude: 5.32, amount: null, currency: null, exchangeRate: null,
  tripCurrency: 'EUR', amountInTripCurrency: null, bookingStatus: 'OPEN', link: null, notes: null, position: 0,
  createdAt: '2026-11-28T12:00:00.000Z', ...over,
});

const form = (over: Partial<ActivityForm> = {}): ActivityForm => ({
  date: '2026-08-03', time: '', title: 'Fjordkurs', category: 'EXCURSION', placeName: '', latitude: null,
  longitude: null, amount: '', currency: 'EUR', rate: '', bookingStatus: 'OPEN', link: '', notes: '', ...over,
});

describe('Aktivitäten: Reisetage', () => {
  it('zählt jeden Tag zwischen Anfang und Ende', () => {
    expect(tripDays('2026-08-01', '2026-08-03')).toEqual(['2026-08-01', '2026-08-02', '2026-08-03']);
  });

  it('ist leer ohne Zeitraum oder mit vertauschten Daten', () => {
    expect(tripDays(null, '2026-08-03')).toEqual([]);
    expect(tripDays('2026-08-03', null)).toEqual([]);
    expect(tripDays('2026-08-03', '2026-08-01')).toEqual([]);
  });

  it('zeigt heute, wenn heute in der Reise liegt', () => {
    expect(initialDay(['2026-08-01', '2026-08-02'], [activity({ date: '2026-08-02' })], '2026-08-02')).toBe('2026-08-02');
  });

  it('zeigt sonst den ersten Tag mit Aktivitäten', () => {
    const list = [activity({ id: 'b', date: '2026-08-02' }), activity({ id: 'a', date: '2026-08-01' })];
    expect(initialDay(['2026-08-01', '2026-08-02', '2026-08-03'], list, '2026-01-01')).toBe('2026-08-02');
  });

  it('fällt auf den ersten Reisetag zurück, wenn nichts geplant ist', () => {
    expect(initialDay(['2026-08-01', '2026-08-02'], [], '2026-01-01')).toBe('2026-08-01');
    expect(initialDay([], [activity()], '2026-08-03')).toBeNull();
  });
});

describe('Aktivitäten: außerhalb des Reisezeitraums', () => {
  const first = activity({ id: '1', date: '2026-08-01', title: 'Ankommen' });
  const last = activity({ id: '2', date: '2026-08-03', title: 'Altstadt' });
  const later = activity({ id: '3', date: '2026-08-09', title: 'Fjordkurs' });
  const list = [first, last, later];

  it('findet Einträge, deren Tag nicht mehr in den Reisetagen liegt', () => {
    expect(outsidePeriod(list, tripDays('2026-08-01', '2026-08-05')).map((a) => a.id)).toEqual(['3']);
    expect(outsidePeriod(list, tripDays('2026-08-02', '2026-08-03')).map((a) => a.id)).toEqual(['1', '3']);
  });

  it('liegt alles außerhalb, wenn die Reise keinen Zeitraum hat', () => {
    expect(outsidePeriod(list, [])).toHaveLength(3);
    expect(outsidePeriod([], [])).toEqual([]);
  });

  it('nennt beim Kürzen des Zeitraums nur die Einträge, die neu herausfallen', () => {
    // 08-01 fällt vorne weg, 08-09 hinten; 08-03 bleibt
    expect(leavingPeriod(list, '2026-08-01', '2026-08-10', '2026-08-02', '2026-08-05').map((a) => a.id)).toEqual(['1', '3']);
    expect(leavingPeriod(list, '2026-08-01', '2026-08-10', '2026-08-01', '2026-08-10')).toEqual([]);
    // ohne neuen Zeitraum gibt es keine Reisetage: alles, was heute drin ist, fällt heraus
    expect(leavingPeriod(list, '2026-08-01', '2026-08-10', undefined, undefined)).toHaveLength(3);
  });

  it('zählt Einträge nicht mit, die schon jetzt außerhalb liegen', () => {
    // heute drin: nur 08-03; 08-01 und 08-09 liegen schon außerhalb und fallen nicht neu heraus
    expect(leavingPeriod(list, '2026-08-02', '2026-08-08', '2026-08-04', '2026-08-08').map((a) => a.id)).toEqual(['2']);
    expect(leavingPeriod(list, '2026-08-02', '2026-08-08', '2026-08-02', '2026-08-04')).toEqual([]);
  });

  it('eine Verlängerung lässt nichts herausfallen', () => {
    expect(leavingPeriod(list, '2026-08-02', '2026-08-03', '2026-07-30', '2026-08-20')).toEqual([]);
  });

  it('nennt die betroffenen Tage, ab dem vierten Tag zusammengefasst', () => {
    expect(leavingDaysLabel([first, last])).toBe(`${formatDate('2026-08-01')}, ${formatDate('2026-08-03')}`);
    expect(leavingDaysLabel([first, first, last, later, activity({ id: '4', date: '2026-08-10' })]))
      .toBe(`${formatDate('2026-08-01')}, ${formatDate('2026-08-03')}, ${formatDate('2026-08-09')} und 1 weitere`);
    expect(leavingDaysLabel([])).toBe('');
  });
});

describe('Aktivitäten: Tagesplan', () => {
  const timed = activity({ id: 't', title: 'Fjordkurs', startTime: '10:00:00' });
  const first = activity({ id: '1', title: 'Idee eins', position: 1 });
  const second = activity({ id: '2', title: 'Idee zwei', position: 2 });
  const other = activity({ id: 'x', title: 'Anderer Tag', date: '2026-08-04' });

  it('filtert den Tag', () => {
    expect(activitiesOn([timed, first, other], '2026-08-03').map((a) => a.id)).toEqual(['t', '1']);
  });

  it('kürzt die Uhrzeit auf Stunden und Minuten', () => {
    expect(timeLabel('10:00:00')).toBe('10:00');
    expect(timeLabel('08:05:00')).toBe('08:05');
    expect(timeLabel(null)).toBe('');
  });

  it('nennt bei festen Terminen den Ort, bei Ideen die Art, dazu Stopps und Kosten', () => {
    const paid = { amount: 45, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 45 };
    expect(planLine(activity({ startTime: '10:00:00', ...paid }))).toBe(`Bergen · ${formatMoney(45, 'EUR')}`);
    expect(planLine(activity({ startTime: '10:00:00', placeName: null, category: 'FOOD' }))).toBe('Essen & Trinken');
    expect(planLine(activity({ startTime: null }))).toBe('Sehenswürdigkeit');
    const stop = { name: 'Fischmarkt', latitude: null, longitude: null, time: null, note: null };
    const tour = { endPlaceName: null, endLatitude: null, endLongitude: null, stops: [stop, stop] };
    expect(planLine(activity({ startTime: null, category: 'TOUR', tour }))).toBe('Tour · 2 Stopps');
  });

  it('beschriftet die Tagesleiste kurz und liest Monat und Zahl der Einträge vor', () => {
    const days = ['2027-02-27', '2027-02-28', '2027-03-01'];
    const plan = [activity({ date: '2027-02-28' }), activity({ date: '2027-03-01' }), activity({ date: '2027-03-01' })];
    expect(dayTabs(days, plan, '2026-12-24')).toEqual([
      { id: '2027-02-27', label: 'Sa 27.', hint: ' Februar', marked: false },
      { id: '2027-02-28', label: 'So 28.', hint: ' Februar, 1 Eintrag', marked: true },
      { id: '2027-03-01', label: 'Mo 1. März', hint: ', 2 Einträge', marked: true },
    ]);
    expect(dayTabs(days, plan, '2027-03-01')[2]).toEqual({ id: '2027-03-01', label: 'Heute', hint: ', Mo 1. März, 2 Einträge', marked: true });
  });

  it('nennt Kosten in Reiserwährung und rechnet Fremdwährungen um', () => {
    const foreign = costLabel(activity({ amount: 4500, currency: 'NOK', exchangeRate: 0.085, amountInTripCurrency: 382.5 }));
    expect(foreign).toBe(`${formatMoney(4500, 'NOK')} ≈ ${formatMoney(382.5, 'EUR')}`);
    expect(costLabel(activity({ amount: 12.5, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 12.5 }))).toBe(formatMoney(12.5, 'EUR'));
    expect(costLabel(activity())).toBe('');
  });

  it('setzt eine Idee auf einen anderen Platz und lässt Einträge mit Uhrzeit vorne', () => {
    const day = [timed, first, second, activity({ id: '3', position: 9 })];
    expect(movedOrder(day, '2', 0)).toEqual(['t', '2', '1', '3']);
    expect(movedOrder(day, '1', 2)).toEqual(['t', '2', '3', '1']);
    expect(movedOrder(day, '3', 0)).toEqual(['t', '3', '1', '2']);
    for (const to of [-1, 0, 3]) expect(movedOrder(day, '1', to)).toBeNull();
  });

  it('sortiert Einträge mit Uhrzeit nicht um', () => {
    expect(movedOrder([timed, first], 't', 1)).toBeNull();
  });
});

describe('Aktivitäten: Formular', () => {
  it('schickt eine Idee ohne Uhrzeit und ohne Kosten', () => {
    expect(checkedActivity(form(), 'EUR')).toMatchObject({
      date: '2026-08-03', startTime: null, title: 'Fjordkurs', category: 'EXCURSION', amount: null, currency: null,
      exchangeRate: null, bookingStatus: 'OPEN',
    });
  });

  it('verlangt einen Titel', () => {
    expect(() => checkedActivity(form({ title: '  ' }), 'EUR')).toThrow('Der Titel der Aktivität fehlt.');
  });

  it('rechnet Kosten in Fremdwährung nur mit Kurs ein', () => {
    expect(() => checkedActivity(form({ amount: '4500', currency: 'NOK' }), 'EUR')).toThrow(
      'Für Kosten in NOK fehlt der Kurs: 1 NOK = ? EUR.',
    );
    expect(checkedActivity(form({ amount: '4.500,00', currency: 'nok', rate: '0,085', time: '10:00' }), 'EUR')).toMatchObject({
      amount: 4500, currency: 'NOK', exchangeRate: 0.085, startTime: '10:00',
    });
  });

  it('setzt den Kurs in Reiserwährung auf 1, egal was getippt wurde', () => {
    expect(checkedActivity(form({ amount: '12,50', rate: '0,5' }), 'EUR')).toMatchObject({ amount: 12.5, currency: 'EUR', exchangeRate: null });
  });

  it('lehnt Kosten von null und unsinnige Beträge ab', () => {
    expect(() => checkedActivity(form({ amount: '0' }), 'EUR')).toThrow('Die Kosten müssen größer als 0 sein.');
    expect(() => checkedActivity(form({ amount: '12,345' }), 'EUR')).toThrow('Kosten als Betrag');
  });

  it('prüft Links und Längen wie das Backend', () => {
    expect(() => checkedActivity(form({ link: 'www.example.test' }), 'EUR')).toThrow('Der Link muss mit http:// oder https:// beginnen.');
    expect(() => checkedActivity(form({ title: 'x'.repeat(201) }), 'EUR')).toThrow('Der Titel ist mit 201 Zeichen zu lang');
    expect(checkedActivity(form({ link: 'https://example.test/kurs', notes: 'Tickets vorbestellen' }), 'EUR')).toMatchObject({
      link: 'https://example.test/kurs', notes: 'Tickets vorbestellen',
    });
  });
});

describe('Reihenfolge eines Tages', () => {
  it('sortiert Einträge mit Uhrzeit nach Zeit, Ideen danach nach Position', () => {
    const a = (id: string, startTime: string | null, position: number) =>
      ({ id, date: '2027-01-02', startTime, position }) as unknown as ActivityDto;
    const list = [a('idee-2', null, 2), a('spaet', '18:00', 0), a('idee-1', null, 1), a('frueh', '09:00', 1)];
    expect(activitiesOn(list, '2027-01-02').map((x) => x.id)).toEqual(['frueh', 'spaet', 'idee-1', 'idee-2']);
  });
});
