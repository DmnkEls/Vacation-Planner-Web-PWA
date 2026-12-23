import { describe, expect, it } from 'vitest';
import type { FlightStatusDto, RouteCostDto, RouteDto, RouteInput, RoutePlaceDto } from '../api/client';
import { formatMoney } from './format';
import {
  SHIFTS, costLabel, flightBadge, shiftedTime, statusByRoute, dayKindLabel, daysOf, durationLabel, emptyRouteForm, inView, instant, legLabel, listPlaceLabel, routeErrors,
  offsetMinutes, missingReturnHint, planDays, placeLabel, routeFormOf, shiftLabel, toOffsetIso, toRouteInput, wallClock, wallDate, zoneOffsetAt, type RouteForm,
} from './routes';

const place = (over: Partial<RoutePlaceDto> = {}): RoutePlaceDto => ({
  code: null, name: null, city: null, latitude: null, longitude: null, resolved: false, ...over,
});
const route = (over: Partial<RouteDto> = {}): RouteDto => ({
  id: 'r1', mode: 'TRAIN',
  from: place({ name: 'Hamburg Hauptbahnhof', city: 'Hamburg' }), to: place({ name: 'Berlin Hbf', city: 'Berlin' }),
  departureAt: '2027-06-14T09:30:00+02:00', arrivalAt: '2027-06-14T13:55:00+02:00',
  departureDay: '2027-06-14', arrivalDay: '2027-06-14',
  number: null, bookingReference: null, seat: null, luggage: null, cost: null, link: null, notes: null,
  createdAt: '2026-11-20T10:00:00.000Z', ...over,
});
const ham = (): RoutePlaceDto =>
  place({ code: 'HAM', name: 'Hamburg Helmut Schmidt Airport', city: 'Hamburg', latitude: 53.630402, longitude: 9.98823, resolved: true });
const lis = (): RoutePlaceDto =>
  place({ code: 'LIS', name: 'Lisbon Humberto Delgado Airport', city: 'Lisbon', latitude: 38.7813, longitude: -9.13592, resolved: true });
const eur = (amount: number): RouteCostDto => ({ amount, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: amount });

describe('Strecken (#21): Zeiten, Orte und Kosten', () => {
  it('liest Zone und Zeitpunkt einer Angabe, unabhängig von der Zeitzone des Browsers', () => {
    expect(offsetMinutes('2027-06-14T09:30:00+02:00')).toBe(120);
    expect(offsetMinutes('2027-06-14T20:15:00-04:00')).toBe(-240);
    expect(offsetMinutes('2027-06-14T09:30:00+05:30')).toBe(330);
    expect(offsetMinutes('2027-06-14T09:30:00Z')).toBe(0);
    expect(offsetMinutes('2027-06-14T09:30:00')).toBe(0);
    expect(instant('2027-06-14T09:30:00+02:00')).toBe(Date.UTC(2027, 5, 14, 7, 30));
    expect(instant('2027-06-14T09:30:00-05:00')).toBe(Date.UTC(2027, 5, 14, 14, 30));
    expect(wallClock('2027-06-14T09:30:00+02:00')).toBe('09:30');
    expect(wallDate('2027-06-14T09:30:00+02:00')).toBe('2027-06-14');
  });

  it('zählt die Tage einer Strecke nach Ortszeit: Abfahrts- und Ankunftstag, über die Datumsgrenze aufsteigend', () => {
    // Abfahrt 14.6. in Frankfurt, Ankunft 15.6. Ortszeit in Tokio
    expect(daysOf({ departureDay: '2027-06-14', arrivalDay: '2027-06-15' })).toEqual(['2027-06-14', '2027-06-15']);
    expect(daysOf({ departureDay: '2027-06-14', arrivalDay: '2027-06-14' })).toEqual(['2027-06-14']);
    // Auckland 27.6., Honolulu 26.6. Ortszeit
    expect(daysOf({ departureDay: '2027-06-27', arrivalDay: '2027-06-26' })).toEqual(['2027-06-26', '2027-06-27']);
    // kaputte Angaben: nur der Abfahrtstag
    expect(daysOf({ departureDay: '2027-06-14', arrivalDay: '' })).toEqual(['2027-06-14']);
    expect(daysOf({ departureDay: '2027-06-14', arrivalDay: '1999-01-01' })).toEqual(['2027-06-14']);
  });

  it('beschreibt die Reisedauer aus Abfahrt und Ankunft', () => {
    expect(durationLabel(route({ arrivalAt: '2027-06-14T12:05:00+01:00' }))).toBe('3 h 35 min');
    expect(durationLabel(route({ arrivalAt: '2027-06-14T13:30:00+02:00' }))).toBe('4 h');
    expect(durationLabel(route({ arrivalAt: '2027-06-14T09:55:00+02:00' }))).toBe('25 min');
    expect(durationLabel(route({ arrivalAt: '2027-06-14T08:55:00+02:00' }))).toBe('–');
    expect(durationLabel(route({ arrivalAt: '' }))).toBe('–');
  });

  it('nennt einen Ort mit Stadt und eine Strecke von Start nach Ziel', () => {
    expect(placeLabel(place({ name: 'Hamburg Hauptbahnhof', city: 'Hamburg' }))).toBe('Hamburg Hauptbahnhof, Hamburg');
    expect(placeLabel(place({ name: 'Ferragudo', city: 'Ferragudo' }))).toBe('Ferragudo');
    expect(placeLabel(place({ code: 'HAM' }))).toBe('HAM');
    expect(placeLabel(place())).toBe('');
    // In der Liste: Flughäfen kurz mit Stadt und Code, frei erfasste Orte wie sonst.
    expect(listPlaceLabel(ham())).toBe('Hamburg (HAM)');
    expect(listPlaceLabel(place({ code: 'QQQ', name: 'Flugplatz Musterstadt', city: 'Musterstadt' }))).toBe('Flugplatz Musterstadt'); // Ort steht schon im Namen
    expect(listPlaceLabel(place({ code: 'ANV', name: 'Anvik Airport', city: null, resolved: true }))).toBe('Anvik Airport (ANV)');
    expect(listPlaceLabel(place({ name: 'Hamburg Hauptbahnhof', city: 'Hamburg' }))).toBe('Hamburg Hauptbahnhof, Hamburg');
    expect(legLabel(route({ from: ham(), to: lis() }))).toBe(
      'Hamburg Helmut Schmidt Airport, Hamburg → Lisbon Humberto Delgado Airport, Lisbon',
    );
  });

  it('zeigt Kosten in der Reiserwährung, Fremdwährung zusätzlich wie erfasst', () => {
    expect(costLabel(null, 'EUR')).toBe('');
    expect(costLabel(eur(189.99), 'EUR')).toBe(formatMoney(189.99, 'EUR'));
    const nok: RouteCostDto = { amount: 1290, currency: 'NOK', exchangeRate: 0.085, amountInTripCurrency: 109.65 };
    expect(costLabel(nok, 'EUR')).toBe(`${formatMoney(109.65, 'EUR')} · ${formatMoney(1290, 'NOK')} erfasst`);
  });
});

describe('Strecken (#21): Tagesplan und Ansichten', () => {
  const on = (day: string, id: string, departureAt: string): RouteDto =>
    route({ id, departureDay: day, arrivalDay: day, departureAt, arrivalAt: `${departureAt.slice(0, 11)}18:00:00${departureAt.slice(-6)}` });

  it('gruppiert nach Abfahrtstag, Tage aufsteigend, Strecken eines Tages nach Abfahrtszeit', () => {
    const days = planDays([
      on('2027-06-20', 'ab', '2027-06-20T11:20:00+01:00'),
      on('2027-06-16', 'spaet', '2027-06-16T15:00:00+02:00'),
      on('2027-06-18', 'mitte', '2027-06-18T08:10:00+01:00'),
      on('2027-06-16', 'frueh', '2027-06-16T09:30:00+02:00'),
    ]);
    expect(days.map((d) => d.day)).toEqual(['2027-06-16', '2027-06-18', '2027-06-20']);
    expect(days[0].routes.map((r) => r.id)).toEqual(['frueh', 'spaet']);
    expect(days.map(dayKindLabel)).toEqual(['Anreise', 'Unterwegs', 'Abreise']);

    expect(days.map((d) => inView(d, 'ALL'))).toEqual([true, true, true]);
    expect(days.map((d) => inView(d, 'ARRIVAL'))).toEqual([true, false, false]);
    expect(days.map((d) => inView(d, 'ON_THE_WAY'))).toEqual([false, true, false]);
    expect(days.map((d) => inView(d, 'DEPARTURE'))).toEqual([false, false, true]);
  });

  it('nennt einen einzelnen Tag „An- und Abreise“ und liefert ohne Strecken keinen Tag', () => {
    expect(planDays([route()]).map(dayKindLabel)).toEqual(['An- und Abreise']);
    expect(planDays([])).toEqual([]);
  });

  it('führt eine Strecke an ihrem Abfahrts- und an ihrem Ankunftstag – am Folgetag vor den Abflügen des Tages', () => {
    const tokyo = route({
      departureAt: '2027-06-14T10:00:00+02:00', arrivalAt: '2027-06-15T06:00:00+09:00',
      departureDay: '2027-06-14', arrivalDay: '2027-06-15',
    });
    const days = planDays([tokyo, on('2027-06-15', 'weiter', '2027-06-15T09:00:00+09:00'), on('2027-06-16', 'heim', '2027-06-16T20:00:00+09:00')]);
    expect(days.map((d) => d.day)).toEqual(['2027-06-14', '2027-06-15', '2027-06-16']);
    expect(days.map((d) => d.routes.map((r) => r.id))).toEqual([['r1'], ['r1', 'weiter'], ['heim']]);
    expect(days.map(dayKindLabel)).toEqual(['Anreise', 'Unterwegs', 'Abreise']);
  });
});

describe('Strecken: Abreise nur nahe am Reiseende', () => {
  const on = (day: string, id: string): RouteDto =>
    route({ id, departureDay: day, arrivalDay: day, departureAt: `${day}T09:00:00+01:00`, arrivalAt: `${day}T11:00:00+01:00` });
  const routes = [on('2027-01-18', 'hin'), on('2027-01-25', 'zug')];

  it('heißt der letzte Tag „Unterwegs“, wenn die Reise noch länger geht', () => {
    expect(planDays(routes, '2027-01-31').map(dayKindLabel)).toEqual(['Anreise', 'Unterwegs']);
    expect(planDays(routes, '2027-01-31').map((d) => d.isDeparture)).toEqual([false, false]);
  });

  it('bleibt „Abreise“ am Reiseende und am Tag davor; ohne Reiseende wie bisher', () => {
    expect(planDays(routes, '2027-01-25').map(dayKindLabel)).toEqual(['Anreise', 'Abreise']);
    expect(planDays(routes, '2027-01-26').map(dayKindLabel)).toEqual(['Anreise', 'Abreise']);
    expect(planDays(routes).map(dayKindLabel)).toEqual(['Anreise', 'Abreise']);
    expect(planDays(routes, null).map(dayKindLabel)).toEqual(['Anreise', 'Abreise']);
  });

  it('weist auf eine fehlende Rückreise hin, sonst nicht', () => {
    const fmt = (d: string) => d.slice(8) + '.';
    expect(missingReturnHint(planDays(routes, '2027-01-31'), '2027-01-31', fmt)).toBe('Rückreise am 31. noch nicht eingetragen.');
    expect(missingReturnHint(planDays(routes, '2027-01-26'), '2027-01-26', fmt)).toBeNull();
    expect(missingReturnHint(planDays(routes), null, fmt)).toBeNull();
    expect(missingReturnHint([], '2027-01-31', fmt)).toBeNull();
  });
});

describe('Strecken (#21): Formular', () => {
  const zone = () => 120;
  const input = (form: RouteForm) => toRouteInput(form, 'EUR', zone);
  /** Request eines gültigen Formulars; wirft für ein ungültiges. */
  const request = (form: RouteForm): RouteInput => {
    const result = input(form);
    if (!result.input) throw new Error(result.error);
    return result.input;
  };
  const flightForm = (over: Partial<RouteForm> = {}): RouteForm => ({
    ...emptyRouteForm('EUR'), mode: 'FLIGHT', fromCode: ' ham ', toCode: 'LIS',
    departure: '2027-06-14T09:30', arrival: '2027-06-14T12:05', shift: -1, number: ' TP 573 ', ...over,
  });
  const errorOf = (over: Partial<RouteForm>): string | null => {
    const result = input(flightForm(over));
    expect(result.input).toBeNull();
    return result.error;
  };
  const NO_TIMES = 'Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.';
  const NO_ZONE = 'Mit diesem Zeitversatz liegt das Ziel in keiner Zeitzone der Welt – bitte den Zeitversatz prüfen.';

  it('beginnt leer mit der Reiserwährung der Kosten', () => {
    expect(emptyRouteForm('CHF')).toMatchObject({ mode: 'CAR', currency: 'CHF', shift: 0, fromCode: '', amount: '', link: '' });
    expect(emptyRouteForm('').currency).toBe('EUR');
  });

  it('setzt das Formular aus einer gespeicherten Strecke auf und liefert dieselben Zeiten zurück', () => {
    const saved = route({
      mode: 'FLIGHT', from: ham(), to: lis(),
      departureAt: '2027-06-14T09:30:00+02:00', arrivalAt: '2027-06-14T12:05:00+01:00',
      number: 'TP 573', cost: eur(189.99), link: 'https://example.test/tp573', notes: 'Online-Check-in ab 24 h vorher',
    });
    const form = routeFormOf(saved, 'EUR');
    // aufgelöste Flughäfen trägt das Formular nur mit ihrem Code, der Zeitversatz folgt aus beiden Zonen
    expect(form).toMatchObject({
      mode: 'FLIGHT', fromCode: 'HAM', fromName: '', fromCity: '', toCode: 'LIS', toName: '', toCity: '',
      departure: '2027-06-14T09:30', arrival: '2027-06-14T12:05', shift: -1,
      number: 'TP 573', amount: '189.99', currency: 'EUR', exchangeRate: '', link: 'https://example.test/tp573',
    });
    expect(request(form)).toMatchObject({
      from: { code: 'HAM', name: null, city: null }, to: { code: 'LIS', name: null, city: null },
      departureAt: '2027-06-14T09:30:00+02:00', arrivalAt: '2027-06-14T12:05:00+01:00',
      number: 'TP 573', link: 'https://example.test/tp573', amount: 189.99, currency: 'EUR', exchangeRate: 1,
    });

    // nicht aufgelöster Code und Kosten in Fremdwährung bleiben erhalten
    const free = routeFormOf(route({
      mode: 'FLIGHT',
      from: place({ code: 'QQQ', name: 'Flughafen des kleinen Orts', city: 'Kleinstadt' }), to: lis(),
      cost: { amount: 1290, currency: 'NOK', exchangeRate: 0.085, amountInTripCurrency: 109.65 },
    }), 'EUR');
    expect(free).toMatchObject({ fromCode: 'QQQ', fromName: 'Flughafen des kleinen Orts', fromCity: 'Kleinstadt', amount: '1290', currency: 'NOK', exchangeRate: '0.085' });
    expect(request(free)).toMatchObject({
      from: { code: 'QQQ', name: 'Flughafen des kleinen Orts', city: 'Kleinstadt' },
      to: { code: 'LIS', name: null, city: null },
      amount: 1290, currency: 'NOK', exchangeRate: 0.085,
    });
  });

  it('baut Ortszeiten mit Zone und kennt die Zeitzonen der Welt in halben Stunden', () => {
    expect(toOffsetIso('2027-06-14T09:30', 120)).toBe('2027-06-14T09:30:00+02:00');
    expect(toOffsetIso('2027-06-14T09:30', -210)).toBe('2027-06-14T09:30:00-03:30');
    expect(toOffsetIso('2027-06-14T09:30:00', 330)).toBe('2027-06-14T09:30:00+05:30');
    expect(toOffsetIso('14.06.2027 09:30', 120)).toBeNull();
    expect(toOffsetIso('2027-06-14T09:30', 841)).toBeNull();
    expect(toOffsetIso('2027-06-14T09:30', 840)).toBe('2027-06-14T09:30:00+14:00');
    expect(toOffsetIso('2027-06-14T09:30', -721)).toBeNull();
    expect(toOffsetIso('2027-06-14T09:30', -720)).toBe('2027-06-14T09:30:00-12:00');
    expect(toOffsetIso('2027-06-14T09:30', 90.5)).toBeNull();

    expect(SHIFTS[0]).toBe(-12);
    expect(SHIFTS.at(-1)).toBe(14);
    expect(SHIFTS).toHaveLength(53);
    expect(SHIFTS.every((s, i) => i === 0 || Math.abs(SHIFTS[i] - SHIFTS[i - 1] - 0.5) < 1e-9)).toBe(true);
    // jeder angebotene Zeitversatz ergibt aus UTC eine gültige Zone des Ziels
    expect(SHIFTS.map((s) => toOffsetIso('2027-06-14T12:05', s * 60)).every((iso) => iso !== null)).toBe(true);

    expect(shiftLabel(0)).toBe('0 h – gleiche Zeitzone');
    expect(shiftLabel(-6)).toBe('−6 h');
    expect(shiftLabel(2)).toBe('+2 h');
    expect(shiftLabel(5.5)).toBe('+5,5 h');
  });

  it('findet die Zone des Browsers auch an einem Wechsel der Sommerzeit', () => {
    const berlin = (ms: number): number => (ms < Date.UTC(2027, 2, 28, 1, 0) ? 60 : 120);
    expect(zoneOffsetAt('2027-03-28T00:30', berlin)).toBe(60);
    expect(zoneOffsetAt('2027-03-28T04:30', berlin)).toBe(120);
    expect(zoneOffsetAt('2027-01-15T12:00', berlin)).toBe(60);
    expect(zoneOffsetAt('morgen', berlin)).toBeNull();
  });

  it('wandelt das Formular in einen Request: Codes in Großbuchstaben, Texte getrimmt, ohne Kosten null', () => {
    const result = input(flightForm());
    if (!result.input) throw new Error(result.error);
    expect(result.error).toBeNull();
    expect(result.input).toMatchObject({
      mode: 'FLIGHT', departureAt: '2027-06-14T09:30:00+02:00', arrivalAt: '2027-06-14T12:05:00+01:00',
      number: 'TP 573', bookingReference: null, seat: null, luggage: null, amount: null, currency: null, exchangeRate: null,
      link: null, notes: null,
    });
    expect(Object.keys(result.input.from).sort()).toEqual(['city', 'code', 'name']);
    expect(result.input.from).toEqual({ code: 'HAM', name: null, city: null });
    expect(result.input.to).toEqual({ code: 'LIS', name: null, city: null });

    // ohne Flug: Start und Ziel als Name mit Ort, ohne Code
    expect(request(flightForm({ mode: 'CAR', carKind: 'RENTAL', fromName: ' Musterstraße 1 ', fromCity: 'Hamburg', toName: 'Hafen' }))).toMatchObject({
      mode: 'CAR', from: { name: 'Musterstraße 1', city: 'Hamburg' }, to: { name: 'Hafen', city: null },
    });

    // die Abfahrt gilt in der Zone des Browsers, die Ankunft liegt um den Zeitversatz daneben
    const west = toRouteInput(flightForm({ fromCode: 'FRA', toCode: 'JFK', departure: '2027-06-14T17:30', arrival: '2027-06-14T20:15', shift: -6 }), 'EUR', () => -300);
    expect(west.input).toMatchObject({ departureAt: '2027-06-14T17:30:00-05:00', arrivalAt: '2027-06-14T20:15:00-11:00' });
  });

  it('Mietwagen oder eigenes Auto ist freiwillig und gehört nur zum Auto', () => {
    const car = { mode: 'CAR' as const, fromName: 'Hafen', toName: 'Hotel' };
    expect(request(flightForm(car))).toMatchObject({ mode: 'CAR', carKind: null });
    expect(request(flightForm({ ...car, carKind: 'OWN' }))).toMatchObject({ mode: 'CAR', carKind: 'OWN' });
    expect(request(flightForm({ ...car, mode: 'TRAIN', carKind: 'OWN' }))).toMatchObject({ carKind: null });
  });

  it('nennt alle fehlenden Angaben auf einmal, danach den ersten Verstoß mit seinem Feld', () => {
    const at = (patch: Partial<RouteForm>) => routeErrors(flightForm(patch), 'EUR', () => 0);
    expect(at({})).toEqual([]);
    expect(at({ fromCode: ' ', toCode: '', departure: '', arrival: '2027-06-14T' }).map((e) => [e.field, e.missing])).toEqual([
      ['from', true], ['to', true], ['departureDate', true], ['departureTime', true], ['arrivalTime', true],
    ]);
    expect(at({ mode: 'TRAIN', fromName: '', toName: 'Lübeck' })).toEqual([
      { field: 'from', message: 'Trag ein, wo die Strecke beginnt.', missing: true },
    ]);
    expect(at({ toCode: 'LI' })).toMatchObject([{ field: 'to' }]);
    expect(at({ arrival: '2027-06-14T01:00' })).toMatchObject([{ field: 'arrivalTime' }]);
    expect(at({ amount: '0' })).toMatchObject([{ field: 'amount' }]);
    expect(at({ amount: '10', currency: 'USD', exchangeRate: '' })).toMatchObject([{ field: 'exchangeRate' }]);
    expect(at({ link: 'example.com' })).toMatchObject([{ field: 'link' }]);
  });

  it('rechnet die Kosten in die Reiserwährung – mit erfasstem Kurs für Fremdwährung', () => {
    expect(request(flightForm({ amount: '400', currency: 'USD', exchangeRate: '0,92' }))).toMatchObject({
      amount: 400, currency: 'USD', exchangeRate: 0.92,
    });
    expect(request(flightForm({ amount: '189,99' }))).toMatchObject({ amount: 189.99, currency: 'EUR', exchangeRate: 1 });
    expect(request(flightForm({ amount: '10', exchangeRate: '1' }))).toMatchObject({ amount: 10, currency: 'EUR', exchangeRate: 1 });
  });

  it('lehnt vor dem Server ab, was das Backend mit 422 ablehnt – mit dessen Meldungen', () => {
    expect(errorOf({ fromCode: 'HA' })).toBe('Ein Flughafencode hat 3 Buchstaben, z. B. HAM.');
    expect(errorOf({ toCode: 'HAM' })).toBe('Abflug und Ankunft sind derselbe Flughafen – bitte das Ziel prüfen.');
    expect(errorOf({ mode: 'CAR', fromName: '', toName: 'Berlin Hbf' })).toBe('Start und Ziel brauchen einen Namen – Adresse, Bahnhof oder Hafen.');
    expect(errorOf({ arrival: '' })).toBe(NO_TIMES);
    expect(errorOf({ departure: 'morgen' })).toBe(NO_TIMES);
    // Ortszeit der Ankunft 11:00 bei −6 h liegt nach der Abfahrt um 09:30 – erst ohne Zeitversatz liegt sie davor
    expect(request(flightForm({ shift: -6, arrival: '2027-06-14T11:00' })).arrivalAt).toBe('2027-06-14T11:00:00-04:00');
    expect(errorOf({ shift: 0, arrival: '2027-06-14T08:00' })).toBe('Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.');
    // aus +02:00 führt nur ein Versatz bis +12 h in eine vorhandene Zeitzone
    expect(request(flightForm({ shift: 12, arrival: '2027-06-14T23:30' })).arrivalAt).toBe('2027-06-14T23:30:00+14:00');
    expect(errorOf({ shift: 12.5 })).toBe(NO_ZONE);
    expect(errorOf({ shift: -14.5 })).toBe(NO_ZONE);

    expect(errorOf({ amount: '0' })).toBe('Die Kosten müssen größer als 0 sein.');
    expect(errorOf({ amount: 'abc' })).toBe('Die Kosten müssen größer als 0 sein.');
    expect(errorOf({ amount: '10', currency: 'EURO' })).toBe('Währung als ISO-4217-Code angeben, z. B. EUR.');
    expect(errorOf({ amount: '10', exchangeRate: '0,9' })).toBe('Kosten in Reiserwährung haben den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
    expect(errorOf({ amount: '400', currency: 'USD' })).toBe('Für Kosten in USD fehlt der Kurs: 1 USD = ? EUR.');
    expect(errorOf({ amount: '400', currency: 'USD', exchangeRate: '0' })).toBe('Der Kurs muss größer als 0 sein.');
    expect(errorOf({ link: 'ftp://example.test/tp573' })).toBe('Der Link muss mit http:// oder https:// beginnen.');
  });
});

describe('Flugstatus (#159)', () => {
  const status = (over: Partial<FlightStatusDto> = {}): FlightStatusDto => ({
    routeId: 'r1', flight: 'LH 400', state: null, cancelled: false, diverted: false, departed: false, arrived: false,
    plannedDeparture: null, expectedDeparture: null, plannedArrival: null, expectedArrival: null,
    departureDelayMinutes: null, arrivalDelayMinutes: null, departureGate: null, departureTerminal: null,
    arrivalTerminal: null, checkedAt: '2027-06-14T08:00:00Z', ...over,
  });

  it('meldet Ausfall und Umleitung vor jeder Verspätung', () => {
    expect(flightBadge(status({ cancelled: true, departureDelayMinutes: 40 }))).toEqual({ label: 'Ausgefallen', tone: 'danger' });
    expect(flightBadge(status({ diverted: true }))).toEqual({ label: 'Umgeleitet', tone: 'danger' });
  });

  it('zeigt Verspätung ab 15 Minuten, darunter pünktlich', () => {
    expect(flightBadge(status({ departureDelayMinutes: 25, expectedDeparture: 'x' }))).toEqual({ label: 'Verspätet +25 min', tone: 'warn' });
    expect(flightBadge(status({ departureDelayMinutes: 95 }))?.label).toBe('Verspätet +1 h 35 min');
    expect(flightBadge(status({ departureDelayMinutes: 5, expectedDeparture: 'x' }))).toEqual({ label: 'Pünktlich', tone: 'ok' });
  });

  it('nimmt nach dem Start die Ankunftsverspätung und meldet die Landung', () => {
    expect(flightBadge(status({ departed: true, departureDelayMinutes: 0, arrivalDelayMinutes: 30 }))?.label).toBe('Verspätet +30 min');
    expect(flightBadge(status({ departed: true, arrived: true }))).toEqual({ label: 'Gelandet', tone: 'ok' });
  });

  it('ohne Angaben des Anbieters gibt es keine Meldung', () => {
    expect(flightBadge(status())).toBeNull();
  });

  it('kennt der Anbieter den Flug ohne erwartete Zeiten, gilt er als planmäßig', () => {
    expect(flightBadge(status({ state: 'Scheduled' }))).toEqual({ label: 'Planmäßig', tone: 'ok' });
    expect(flightBadge(status({ state: 'Scheduled', departed: true }))?.label).toBe('Unterwegs');
  });

  it('zeigt geänderte Zeit mit Datum bei Tageswechsel, sonst nichts', () => {
    const a = '2027-06-14T11:00:00+02:00';
    expect(shiftedTime('Abflug', a, '2027-06-14T11:25:00+02:00')).toBe('Abflug 11:00 → jetzt 11:25');
    expect(shiftedTime('Abflug', a, '2027-06-14T11:00:00+02:00')).toBeNull();
    expect(shiftedTime('Abflug', '2027-06-14T23:30:00+02:00', '2027-06-15T00:10:00+02:00')).toBe('Abflug 23:30 → jetzt 00:10 (15.06.)');
    expect(shiftedTime('Ankunft', a, null)).toBeNull();
  });

  it('ordnet Status der Strecke zu', () => {
    expect(statusByRoute([status({ routeId: 'a' }), status({ routeId: 'b' })]).get('b')?.routeId).toBe('b');
  });
});
