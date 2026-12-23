import { describe, expect, it } from 'vitest';
import { mockRequest } from './mockApi';
import type {
  AccommodationOptionDto, ActivityDto, AirportDto, BudgetDto, CostItemDto, CostSplitDto, DeadlineOverviewDto, DeadlinesDto,
  LeaveEntryDto, LeaveRecommendationDto, LeaveSettingsDto, NotificationSettingsDto, PushSubscriptionDto, RouteDto, TripDto,
  TripLeaveCostDto, YearLeaveDto,
} from '../api/client';
import { MIGRATED_TITLE, markPaymentPaid, openPayments } from '../lib/budget';

const post = <T = TripDto>(path: string, body: unknown) => mockRequest<T>(path, { method: 'POST', body: JSON.stringify(body) });
const put = <T = TripDto>(path: string, body: unknown) => mockRequest<T>(path, { method: 'PUT', body: JSON.stringify(body) });

describe('Mock-Backend: Statusmodell', () => {
  it('legt eine Idee an und wechselt den Status nur entlang des Modells', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Nur eine Idee' }) });
    expect(trip.status).toBe('IDEA');

    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' })).rejects.toThrow('Zeitraum');
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).rejects.toThrow('nicht erlaubt');

    const reserved = await (async () => {
      await put(`/api/v1/trips/${trip.id}`, { title: 'Nur eine Idee', startDate: '2027-05-01', endDate: '2027-05-05' });
      return mockRequest<TripDto>(`/api/v1/trips/${trip.id}/status`, { method: 'POST', body: JSON.stringify({ status: 'RESERVED' }) });
    })();
    expect(reserved.status).toBe('RESERVED');
    // die Stammdaten bleiben beim Statuswechsel erhalten
    expect(reserved.startDate).toBe('2027-05-01');
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' })).rejects.toThrow('nicht erlaubt');
  });
});

describe('Mock-Backend: mögliche Zeiträume (#17)', () => {
  const period = (tripId: string, startDate: string, endDate: string, preferred = false) =>
    post<TripDto>(`/api/v1/trips/${tripId}/periods`, { startDate, endDate, preferred });
  const status = (tripId: string, s: string) => post<TripDto>(`/api/v1/trips/${tripId}/status`, { status: s });

  it('legt eine Idee mit Zeitraum an und macht diesen zum bevorzugten Zeitraum', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Sizilien', startDate: '2027-09-04', endDate: '2027-09-18' }) });
    expect(trip.periods).toEqual([expect.objectContaining({ startDate: '2027-09-04', endDate: '2027-09-18', preferred: true })]);
  });

  it('sammelt Möglichkeiten und hält genau einen bevorzugten – Start und Ende der Idee folgen ihm', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Sizilien' }) });
    expect(trip.periods).toEqual([]);

    // nicht bevorzugt angelegt: die Idee bleibt ohne Zeitraum, bis einer bevorzugt wird
    const first = await period(trip.id, '2027-09-04', '2027-09-18');
    expect(first.periods).toHaveLength(1);
    expect(first.periods![0].preferred).toBe(false);
    expect(first.startDate).toBeUndefined();

    const second = await period(trip.id, '2027-10-02', '2027-10-10', true);
    expect(second.periods!.map((p) => p.preferred)).toEqual([false, true]);
    expect(second.startDate).toBe('2027-10-02');
    expect(second.endDate).toBe('2027-10-10');

    // ohne bevorzugt angelegt: der bisherige bleibt bevorzugt
    const third = await period(trip.id, '2027-11-20', '2027-11-21');
    expect(third.periods!.map((p) => p.preferred)).toEqual([false, true, false]);
    expect(third.startDate).toBe('2027-10-02');

    // anderen bevorzugen → genau einer, Zeitraum der Idee springt mit
    const firstId = third.periods![0].id;
    const switched = await put<TripDto>(`/api/v1/trips/${trip.id}/periods/${firstId}`, { preferred: true });
    expect(switched.periods!.map((p) => p.preferred)).toEqual([true, false, false]);
    expect(switched.startDate).toBe('2027-09-04');

    // zurücknehmen des Sterns → Idee ohne Zeitraum
    const demoted = await put<TripDto>(`/api/v1/trips/${trip.id}/periods/${firstId}`, { preferred: false });
    expect(demoted.periods!.every((p) => !p.preferred)).toBe(true);
    expect(demoted.startDate).toBeUndefined();

    // löschen
    const removed = await mockRequest<undefined>(`/api/v1/trips/${trip.id}/periods/${firstId}`, { method: 'DELETE' });
    expect(removed).toBeUndefined();
    const after = await mockRequest<TripDto>(`/api/v1/trips/${trip.id}`);
    expect(after.periods!.map((p) => p.startDate)).toEqual(['2027-10-02', '2027-11-20']);
    expect(after.startDate).toBeUndefined();
  });

  it('lehnt Duplikate, ungültige Zeiträume, fremde IDs und zu viele Möglichkeiten wie das Backend ab', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Sizilien' }) });
    await period(trip.id, '2027-09-04', '2027-09-18');
    await expect(period(trip.id, '2027-09-04', '2027-09-18')).rejects.toThrow('schon als Möglichkeit');
    await expect(period(trip.id, '2027-09-18', '2027-09-04')).rejects.toThrow('Enddatum');
    await expect(period(trip.id, '', '2027-09-04')).rejects.toThrow('Start- und Enddatum');
    await expect(put<TripDto>(`/api/v1/trips/${trip.id}/periods/gibt-es-nicht`, { preferred: true })).rejects.toThrow('nicht gefunden');
    for (let i = 0; i < 11; i++) await period(trip.id, `2028-0${(i % 8) + 1}-0${i + 1}`, `2028-0${(i % 8) + 1}-1${i + 1}`);
    const full = await mockRequest<TripDto>(`/api/v1/trips/${trip.id}`);
    expect(full.periods).toHaveLength(12);
    // mehr als 12: die älteste nicht bevorzugte Möglichkeit weicht
    const over = await period(trip.id, '2028-10-01', '2028-10-05');
    expect(over.periods).toHaveLength(12);
    expect(over.periods!.some((p) => p.startDate === '2027-09-04')).toBe(false);
  });

  it('sperrt die Möglichkeiten ab „festgelegt“ und behält sie beim Reservieren', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Sizilien', startDate: '2027-09-04', endDate: '2027-09-18' }) });
    await period(trip.id, '2027-10-02', '2027-10-10');
    const reserved = await status(trip.id, 'RESERVED');
    expect(reserved.periods).toHaveLength(2);
    expect(reserved.startDate).toBe('2027-09-04');
    await expect(period(trip.id, '2027-11-01', '2027-11-03')).resolves.toBeDefined();

    // Idee: Zeitraum der Reise ändern → passende Möglichkeit wird bevorzugt
    await status(trip.id, 'IDEA');
    const realigned = await put<TripDto>(`/api/v1/trips/${trip.id}`, { title: 'Sizilien', startDate: '2027-10-02', endDate: '2027-10-10' });
    expect(realigned.startDate).toBe('2027-10-02');
    expect(realigned.periods!.map((p) => p.preferred)).toEqual([false, true, false]);

    // Zeitraum wegnehmen → kein bevorzugter mehr
    const cleared = await put<TripDto>(`/api/v1/trips/${trip.id}`, { title: 'Sizilien' });
    expect(cleared.startDate).toBeUndefined();
    expect(cleared.periods!.every((p) => !p.preferred)).toBe(true);

    // festgelegt: keine Änderungen mehr, Möglichkeiten entfallen
    await put<TripDto>(`/api/v1/trips/${trip.id}`, { title: 'Sizilien', startDate: '2027-10-02', endDate: '2027-10-10' });
    const planned = await status(trip.id, 'RESERVED').then((t: TripDto) => status(t.id, 'PLANNED'));
    expect(planned.periods).toEqual([]);
    await expect(period(planned.id, '2027-11-01', '2027-11-03')).rejects.toThrow('nur bei Ideen');
    await expect(mockRequest(`/api/v1/trips/${planned.id}/periods/x`, { method: 'DELETE' })).rejects.toThrow('nur bei Ideen');

    // zurück zu reserviert: der Zeitraum der Reise ist wieder der bevorzugte
    const back = await status(planned.id, 'RESERVED');
    expect(back.periods).toHaveLength(1);
    expect(back.periods![0]).toMatchObject({ startDate: '2027-10-02', endDate: '2027-10-10', preferred: true });
  });
});

describe('Mock-Backend: Feiertage (#17)', () => {
  const get = (query: string) => mockRequest<{ date: string; name: string }[]>(`/api/v1/holidays?${query}`);

  it('liefert 2027 bundesweit und die Landesfeiertage nach Bundesland (Ostern 28.3.2027)', async () => {
    const national = await get('from=2027-01-01&to=2027-12-31');
    expect(national.map((h) => h.date)).toEqual([
      '2027-01-01', '2027-03-26', '2027-03-29', '2027-05-01', '2027-05-06', '2027-05-17', '2027-10-03', '2027-12-25', '2027-12-26',
    ]);
    expect(national.find((h) => h.date === '2027-03-26')?.name).toBe('Karfreitag');
    expect(national.find((h) => h.date === '2027-05-06')?.name).toBe('Christi Himmelfahrt');

    const nrw = (await get('from=2027-01-01&to=2027-12-31&subdivision=nw')).map((h) => h.date);
    expect(nrw).toEqual(['2027-01-01', '2027-03-26', '2027-03-29', '2027-05-01', '2027-05-06', '2027-05-17', '2027-05-27', '2027-10-03', '2027-11-01', '2027-12-25', '2027-12-26']);
    expect(nrw).toContain('2027-05-27'); // Fronleichnam
    const by = (await get('from=2027-01-01&to=2027-12-31&subdivision=by')).map((h) => h.date);
    expect(by).toEqual(['2027-01-01', '2027-01-06', '2027-03-26', '2027-03-29', '2027-05-01', '2027-05-06', '2027-05-17', '2027-05-27', '2027-10-03', '2027-11-01', '2027-12-25', '2027-12-26']);
    const bb = (await get('from=2027-01-01&to=2027-12-31&subdivision=bb')).map((h) => h.date);
    expect(bb).toContain('2027-10-31'); // Reformationstag
    expect(bb).not.toContain('2027-11-01'); // kein Allerheiligen in Brandenburg
    const sh = (await get('from=2027-01-01&to=2027-12-31&subdivision=sh')).map((h) => h.date);
    expect(sh).toEqual(national.map((h) => h.date));
    const sn = (await get('from=2027-01-01&to=2027-12-31&subdivision=sn')).map((h) => h.date);
    expect(sn).toContain('2027-11-17'); // Buß- und Bettag
  });

  it('grenzt auf den Zeitraum ein und validiert die Parameter', async () => {
    const may = await get('from=2027-05-01&to=2027-05-31&subdivision=nw');
    expect(may.map((h) => h.name)).toEqual(['Tag der Arbeit', 'Christi Himmelfahrt', 'Pfingstmontag', 'Fronleichnam']);
    await expect(get('from=2027-05-31&to=2027-05-01')).rejects.toThrow('Bis-Datum');
    await expect(get('from=&to=2027-05-01')).rejects.toThrow('benötigt');
    await expect(get('from=2026-01-01&to=2027-12-31')).rejects.toThrow('400 Tagen');
    await expect(get('from=2027-05-01&to=2027-05-31&subdivision=xx')).rejects.toThrow('Bundesland');
    await expect(get('from=2027-05-01&to=2027-05-31&subdivision=de')).resolves.toHaveLength(3);
  });
});

describe('Mock-Backend: Zeitraum reservieren (#18)', () => {
  const create = (title: string) =>
    mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title }) });
  const period = (tripId: string, startDate: string, endDate: string, preferred = false) =>
    post<TripDto>(`/api/v1/trips/${tripId}/periods`, { startDate, endDate, preferred });
  const status = (tripId: string, s: string, periodId?: string) =>
    post<TripDto>(`/api/v1/trips/${tripId}/status`, periodId ? { status: s, periodId } : { status: s });

  it('reserviert für einen der gesammelten Zeiträume, und die Reservierung wandert mit dem Stern', async () => {
    const trip = await create('Norwegen');
    await period(trip.id, '2027-03-03', '2027-03-15', true);
    await period(trip.id, '2027-03-31', '2027-04-09');
    const collected = await period(trip.id, '2027-05-06', '2027-05-15');
    const [first, second, third] = collected.periods!;

    // nur eigene Zeiträume, und nur beim Reservieren wird einer mitgegeben
    await expect(status(trip.id, 'RESERVED', 'fremd')).rejects.toThrow('nicht gefunden');
    await expect(status(trip.id, 'PLANNED', second.id)).rejects.toThrow('nur beim Reservieren');
    expect(collected.status).toBe('IDEA');

    const reserved = await status(trip.id, 'RESERVED', second.id);
    expect(reserved.status).toBe('RESERVED');
    expect(reserved.startDate).toBe('2027-03-31');
    expect(reserved.endDate).toBe('2027-04-09');
    expect(reserved.periods).toHaveLength(3);
    expect(reserved.periods!.filter((p) => p.preferred).map((p) => p.id)).toEqual([second.id]);

    // anderen Zeitraum reservieren: die Reservierung wandert mit, Alternativen bleiben
    const moved = await put<TripDto>(`/api/v1/trips/${trip.id}/periods/${first.id}`, { preferred: true });
    expect(moved.startDate).toBe('2027-03-03');
    expect(moved.status).toBe('RESERVED');
    // eine reservierte Reise verliert ihren Zeitraum nicht
    await expect(put(`/api/v1/trips/${trip.id}/periods/${first.id}`, { preferred: false })).rejects.toThrow('bevorzugten Zeitraum');
    await expect(mockRequest(`/api/v1/trips/${trip.id}/periods/${first.id}`, { method: 'DELETE' })).rejects.toThrow('nicht entfernen');
    await expect(put<TripDto>(`/api/v1/trips/${trip.id}`, { title: 'Norwegen' })).rejects.toThrow('braucht die Reise einen Zeitraum');

    // Zeitraum der reservierten Reise bearbeiten: der bevorzugte folgt (hier auf die passende Alternative)
    const edited = await put<TripDto>(`/api/v1/trips/${trip.id}`, { title: 'Norwegen', startDate: third.startDate, endDate: third.endDate });
    expect(edited.startDate).toBe('2027-05-06');
    expect(edited.periods!.filter((p) => p.preferred).map((p) => p.id)).toEqual([third.id]);
  });

  it('hebt die Reservierung ohne Datenverlust auf und reserviert jederzeit erneut', async () => {
    const trip = await create('Lissabon');
    await period(trip.id, '2027-06-12', '2027-06-18', true);
    await period(trip.id, '2027-07-03', '2027-07-10');
    const reserved = await status(trip.id, 'RESERVED');
    expect(reserved.startDate).toBe('2027-06-12');

    const idea = await status(trip.id, 'IDEA');
    expect(idea.status).toBe('IDEA');
    expect(idea.startDate).toBe(reserved.startDate);
    expect(idea.periods).toHaveLength(2);
    expect(idea.periods!.filter((p) => p.preferred).map((p) => p.startDate)).toEqual(['2027-06-12']);

    const again = await status(trip.id, 'RESERVED');
    expect(again.status).toBe('RESERVED');
    expect(again.startDate).toBe('2027-06-12');
    expect(again.periods).toHaveLength(2);

    // festlegen: Zeitraum steht, Möglichkeiten entfallen; zurück auf reserviert bleibt der Zeitraum
    const planned = await status(trip.id, 'PLANNED');
    expect(planned.periods).toEqual([]);
    expect(planned.startDate).toBe('2027-06-12');
  });
});

describe('Mock-Backend: Unterkunfts-Optionen (#19)', () => {
  const plannedTrip = async (title: string) => {
    const trip = await post<TripDto>('/api/v1/trips', { title, startDate: '2027-05-20', endDate: '2027-05-23' });
    await post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' });
    await post(`/api/v1/trips/${trip.id}/status`, { status: 'PLANNED' });
    return trip;
  };

  it('sammelt Optionen, rechnet Fremdwährung um und ersetzt Details ohne den Status zu ändern', async () => {
    const trip = await plannedTrip('Norwegen');
    const base = `/api/v1/trips/${trip.id}/accommodation-options`;

    const first = await post<AccommodationOptionDto>(base, { name: 'Fjordhus', amount: 120, priceUnit: 'PER_NIGHT', nights: 3 });
    expect(first).toMatchObject({
      tripId: trip.id, status: 'WATCHING', currency: 'EUR', exchangeRate: 1, tripCurrency: 'EUR',
      pricePerNight: 120, priceTotal: 360, pricePerNightInTripCurrency: 120, priceTotalInTripCurrency: 360, board: 'NONE',
    });
    const second = await post<AccommodationOptionDto>(base, {
      name: 'Hyttelaget', amount: 4500, priceUnit: 'TOTAL', nights: 3, currency: 'NOK', exchangeRate: 0.085,
    });
    expect(first.id).toMatch(/^a\d+$/);
    expect(second).toMatchObject({
      currency: 'NOK', exchangeRate: 0.085, pricePerNight: 1500, priceTotal: 4500,
      pricePerNightInTripCurrency: 127.5, priceTotalInTripCurrency: 382.5,
    });
    // ohne Preis bleiben Währung, Kurs und Einheit leer
    expect(await post<AccommodationOptionDto>(base, { name: 'Noch offen' })).toMatchObject({
      amount: null, priceUnit: null, currency: null, exchangeRate: null, priceTotalInTripCurrency: null,
    });
    await expect(post(base, { name: 'Ohne Kurs', amount: 100, currency: 'USD' })).rejects.toThrow('fehlt der Kurs');
    await expect(post(base, { name: 'Zu kurz', amount: 100, nights: 400 })).rejects.toThrow('zwischen 1 und 365');
    await expect(post(base, { name: 'Kein Preis', amount: 0 })).rejects.toThrow('größer als 0');
    await expect(post(base, { name: 'Link', link: 'ftp://example.test' })).rejects.toThrow('http:// oder https://');

    const replaced = await put<AccommodationOptionDto>(`${base}/${first.id}`, { name: 'Fjordhus Cabin', amount: 130, priceUnit: 'PER_NIGHT', nights: 4 });
    expect(replaced).toMatchObject({ name: 'Fjordhus Cabin', status: 'WATCHING', createdAt: first.createdAt, priceTotal: 520 });
    expect((await mockRequest<AccommodationOptionDto[]>(base)).map((o) => o.name)).toEqual(['Fjordhus Cabin', 'Hyttelaget', 'Noch offen']);

    await expect(mockRequest(`${base}/${first.id}`, { method: 'DELETE' })).resolves.toBeUndefined();
    expect((await mockRequest<AccommodationOptionDto[]>(base)).map((o) => o.name)).toEqual(['Hyttelaget', 'Noch offen']);
  });

  it('gebuchte Optionen zählen als Unterkunft der Reise und sind erst nach einem Statuswechsel löschbar', async () => {
    const trip = await plannedTrip('Lissabon');
    const base = `/api/v1/trips/${trip.id}/accommodation-options`;
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).rejects.toThrow('Unterkunft');

    const created = await post<AccommodationOptionDto>(base, {
      name: 'Casa da Praia', amount: 98, priceUnit: 'PER_NIGHT', nights: 3,
      stay: { checkInDate: '2027-05-20', checkInTime: '15:00', checkOutDate: '2027-05-23', checkOutTime: '11:00', bookingReference: 'ALG-1' },
    });
    expect(created).toMatchObject({ position: 1, stay: { checkInDate: '2027-05-20', checkInTime: '15:00', bookingReference: 'ALG-1' } });
    const booked = await post<AccommodationOptionDto>(`${base}/${created.id}/status`, { status: 'BOOKED' });
    expect(booked.status).toBe('BOOKED');

    expect((await post<TripDto>(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).status).toBe('BOOKED');
    await expect(mockRequest(`${base}/${created.id}`, { method: 'DELETE' })).rejects.toThrow('gebucht');

    // zurück von „gebucht“ geht immer – etwa nach einer Stornierung
    expect((await post<AccommodationOptionDto>(`${base}/${created.id}/status`, { status: 'DISCARDED' })).status).toBe('DISCARDED');
    await expect(mockRequest(`${base}/${created.id}`, { method: 'DELETE' })).resolves.toBeUndefined();
    await expect(mockRequest(`${base}/${created.id}`, { method: 'DELETE' })).rejects.toThrow('nicht gefunden');
  });

  it('verlangt für „gebucht“ einen Zeitraum im Reisezeitraum ohne Überschneidung (#20)', async () => {
    const trip = await plannedTrip('Lissabon'); // 20. – 23. Mai 2027
    const base = `/api/v1/trips/${trip.id}/accommodation-options`;
    const first = await post<AccommodationOptionDto>(base, { name: 'Casa da Praia', amount: 98, nights: 3 });
    await expect(post(`${base}/${first.id}/status`, { status: 'BOOKED' })).rejects.toThrow('Gebuchte Unterkünfte brauchen Check-in und Check-out');
    await expect(post(base, { name: 'Hotel', stay: { checkInDate: '2027-05-20' } })).rejects.toThrow('Check-in und Check-out gehören zusammen');
    await expect(post(base, { name: 'Hotel', stay: { checkInDate: '2027-05-23', checkOutDate: '2027-05-20' } }))
      .rejects.toThrow('Der Check-out muss nach dem Check-in liegen.');

    const booked = await put<AccommodationOptionDto>(`${base}/${first.id}`, {
      name: 'Casa da Praia', amount: 98, nights: 3,
      stay: { checkInDate: '2027-05-20', checkInTime: '15:00', checkOutDate: '2027-05-22', checkOutTime: '11:00' },
    });
    expect(booked).toMatchObject({ position: 1, stay: { checkInDate: '2027-05-20', checkInTime: '15:00' } });
    expect((await post<AccommodationOptionDto>(`${base}/${first.id}/status`, { status: 'BOOKED' })).status).toBe('BOOKED');

    const second = await post<AccommodationOptionDto>(base, { name: 'Hotel Baixa', amount: 300 });
    expect(second.position).toBe(2);
    await expect(post(`${base}/${second.id}/status`, { status: 'BOOKED' })).rejects.toThrow('Check-in und Check-out');

    // Noch nicht gebucht darf der Zeitraum offen liegen: erst „gebucht“ prüft Reisezeitraum (20.–23. Mai) und Überschneidung
    const details = (stay: Record<string, string>) => put<AccommodationOptionDto>(`${base}/${second.id}`, { name: 'Hotel Baixa', amount: 300, stay });
    expect((await details({ checkInDate: '2027-05-22', checkOutDate: '2027-05-25' })).stay.checkOutDate).toBe('2027-05-25');
    await expect(post(`${base}/${second.id}/status`, { status: 'BOOKED' })).rejects.toThrow('nicht im Reisezeitraum (20.05.2027 bis 23.05.2027)');
    await details({ checkInDate: '2027-05-21', checkOutDate: '2027-05-22' });
    await expect(post(`${base}/${second.id}/status`, { status: 'BOOKED' }))
      .rejects.toThrow('überschneidet sich mit der gebuchten Unterkunft „Casa da Praia“');

    // gleicher Wechseltag mit Uhrzeit ist kein Konflikt: raus 11 Uhr, rein 15 Uhr
    const changed = await details({ checkInDate: '2027-05-22', checkInTime: '15:00', checkOutDate: '2027-05-23', checkOutTime: '10:00' });
    expect(changed.stay.checkInTime).toBe('15:00');
    expect((await post<AccommodationOptionDto>(`${base}/${second.id}/status`, { status: 'BOOKED' })).status).toBe('BOOKED');
  });

  it('speichert die Reihenfolge und besteht auf der vollständigen Liste (#20)', async () => {
    const trip = await plannedTrip('Norwegen');
    const base = `/api/v1/trips/${trip.id}/accommodation-options`;
    const [a, b, c] = await Promise.all(['Fjordhus', 'Hyttelaget', 'Marken'].map((name) =>
      post<AccommodationOptionDto>(base, { name })));
    expect([a, b, c].map((o) => o.position)).toEqual([1, 2, 3]);

    const order = (ids: string[]) => put(base + '/order', { optionIds: ids });
    await expect(order([a.id, c.id])).rejects.toThrow('Die Reihenfolge muss genau die Unterkünfte der Reise enthalten');
    await expect(order([a.id, b.id, c.id, a.id])).rejects.toThrow('Die Reihenfolge muss genau die Unterkünfte der Reise enthalten');
    await expect(order([a.id, c.id, b.id])).resolves.toBeUndefined();
    expect((await mockRequest<AccommodationOptionDto[]>(base)).map((o) => [o.name, o.position])).toEqual([['Fjordhus', 1], ['Marken', 2], ['Hyttelaget', 3]]);

    await order([c.id, a.id, b.id]);
    expect((await mockRequest<AccommodationOptionDto[]>(base)).map((o) => [o.name, o.position])).toEqual([['Marken', 1], ['Fjordhus', 2], ['Hyttelaget', 3]]);
    // neue Optionen kommen ans Ende
    expect((await post<AccommodationOptionDto>(base, { name: 'Spichern' })).position).toBe(4);
  });

  it('löscht die Optionen mit der Reise', async () => {
    const trip = await plannedTrip('Weg damit');
    await post(`/api/v1/trips/${trip.id}/accommodation-options`, { name: 'Alt und weg', amount: 100 });
    await mockRequest(`/api/v1/trips/${trip.id}`, { method: 'DELETE' });
    await expect(mockRequest<AccommodationOptionDto[]>(`/api/v1/trips/${trip.id}/accommodation-options`)).rejects.toThrow('Trip nicht gefunden');
  });
});

describe('Mock-Backend: Strecken (#21)', () => {
  const plannedTrip = async (title: string) => {
    const trip = await post<TripDto>('/api/v1/trips', { title, startDate: '2027-05-20', endDate: '2027-05-23' });
    await post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' });
    await post(`/api/v1/trips/${trip.id}/status`, { status: 'PLANNED' });
    return trip;
  };
  const flight = {
    mode: 'FLIGHT', from: { code: 'ham' }, to: { code: 'LIS' },
    departureAt: '2027-06-14T09:30:00+02:00', arrivalAt: '2027-06-14T12:05:00+01:00',
    number: 'TP 573', amount: 189.99, currency: 'EUR',
  };

  it('löst bekannte Flughafencodes auf und zählt den Ankunftstag am Ankunftsort', async () => {
    expect(await mockRequest<AirportDto>('/api/v1/airports/ham')).toMatchObject({
      iata: 'HAM', name: 'Hamburg Helmut Schmidt Airport', city: 'Hamburg', latitude: 53.630402,
    });
    await expect(mockRequest('/api/v1/airports/QQQ')).rejects.toThrow('nicht im Verzeichnis');

    const trip = await plannedTrip('Portugal');
    const created = await post<RouteDto>(`/api/v1/trips/${trip.id}/routes`, flight);
    expect(created).toMatchObject({
      mode: 'FLIGHT', departureDay: '2027-06-14', arrivalDay: '2027-06-14', number: 'TP 573',
      from: { code: 'HAM', name: 'Hamburg Helmut Schmidt Airport', city: 'Hamburg', resolved: true },
      to: { code: 'LIS', city: 'Lisbon', resolved: true },
      cost: { amount: 189.99, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 189.99 },
    });
    expect(created).not.toHaveProperty('tripId');

    // Abendflug nach New York: 20:15 Ortszeit – dort derselbe Kalendertag, obwohl es in Frankfurt schon der nächste ist
    const night = await post<RouteDto>(`/api/v1/trips/${trip.id}/routes`, {
      mode: 'FLIGHT', from: { code: 'FRA' }, to: { code: 'JFK' },
      departureAt: '2027-06-15T17:30:00+02:00', arrivalAt: '2027-06-15T20:15:00-04:00',
      amount: 400, currency: 'USD', exchangeRate: 0.92,
    });
    expect(night).toMatchObject({
      departureDay: '2027-06-15', arrivalDay: '2027-06-15',
      to: { code: 'JFK', name: 'JFK', resolved: false },
      cost: { amount: 400, currency: 'USD', exchangeRate: 0.92, amountInTripCurrency: 368 },
    });
  });

  it('sortiert nach Abfahrtszeit und filtert den Tagesplan nach Tag', async () => {
    const list = await mockRequest<RouteDto[]>('/api/v1/trips/t1/routes');
    expect(list.map((r) => r.id)).toEqual(['r1', 'r2', 'r3', 'r4', 'r5']);
    const days = [...new Set(list.map((r) => r.departureDay))];
    expect(days).toEqual([...days].sort());
    expect(days).toHaveLength(3);
    expect((await mockRequest<RouteDto[]>(`/api/v1/trips/t1/routes?on=${days[0]}`)).map((r) => r.id)).toEqual(['r1', 'r2']);
    expect((await mockRequest<RouteDto[]>(`/api/v1/trips/t1/routes?on=${days[1]}`)).map((r) => r.id)).toEqual(['r3']);
    expect((await mockRequest<RouteDto[]>(`/api/v1/trips/t1/routes?on=${days[2]}`)).map((r) => r.id)).toEqual(['r4', 'r5']);
    expect((await mockRequest<RouteDto[]>('/api/v1/trips/t2/routes')).map((r) => r.id)).toEqual(['r8', 'r9']);
  });

  it('lässt VIEWER nur lesen: anlegen, ersetzen und löschen abgelehnt wie im Backend', async () => {
    const base = '/api/v1/trips/t2/routes';
    await expect(post(base, flight)).rejects.toThrow('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    await expect(put(`${base}/r8`, flight)).rejects.toThrow('Rolle EDITOR oder OWNER');
    await expect(mockRequest(`${base}/r8`, { method: 'DELETE' })).rejects.toThrow('Rolle EDITOR oder OWNER');
    expect((await mockRequest<RouteDto[]>(base)).map((r) => r.id)).toEqual(['r8', 'r9']);
    expect((await mockRequest<RouteDto>(`${base}/r8`)).number).toBe('OS 172');
  });

  it('ersetzt und löscht Strecken und prüft Eingaben wie das Backend', async () => {
    const trip = await plannedTrip('Hin und zurück');
    const base = `/api/v1/trips/${trip.id}/routes`;
    await expect(post(base, { ...flight, arrivalAt: '2027-06-14T08:00:00+01:00' })).rejects.toThrow('Die Ankunft liegt vor der Abfahrt');
    await expect(post(base, { ...flight, to: { code: 'HAM' } })).rejects.toThrow('derselbe Flughafen');
    await expect(post(base, { mode: 'CAR', from: { name: '' }, to: { name: 'Hafen' }, departureAt: flight.departureAt, arrivalAt: flight.arrivalAt }))
      .rejects.toThrow('Start und Ziel brauchen einen Namen');
    await expect(post(base, { ...flight, amount: 100, currency: 'USD' })).rejects.toThrow('Für Kosten in USD fehlt der Kurs');

    const created = await post<RouteDto>(base, {
      mode: 'TRAIN', from: { name: 'Hamburg Hauptbahnhof', city: 'Hamburg' }, to: { name: 'Lissabon Oriente', city: 'Lisbon' },
      departureAt: '2027-06-14T08:00:00+02:00', arrivalAt: '2027-06-14T09:00:00+02:00',
    });
    expect(created).toMatchObject({ mode: 'TRAIN', from: { code: null, name: 'Hamburg Hauptbahnhof', city: 'Hamburg', resolved: false }, cost: null });

    const replaced = await put<RouteDto>(`${base}/${created.id}`, { ...flight, number: 'TP 574' });
    expect(replaced).toMatchObject({ id: created.id, createdAt: created.createdAt, mode: 'FLIGHT', number: 'TP 574', cost: { amountInTripCurrency: 189.99 } });

    // eine Strecke der anderen Reise gilt für diese als nicht vorhanden
    await expect(mockRequest(`${base}/r6`)).rejects.toThrow('Strecke nicht gefunden');
    await expect(mockRequest(`${base}/${created.id}`, { method: 'DELETE' })).resolves.toBeUndefined();
    await expect(mockRequest(`${base}/${created.id}`, { method: 'DELETE' })).rejects.toThrow('Strecke nicht gefunden');
    expect(await mockRequest<RouteDto[]>(base)).toEqual([]);
  });

  it('zählt Strecken für „gebucht“ und löscht sie mit der Reise', async () => {
    const trip = await plannedTrip('Nur Anreise');
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).rejects.toThrow('Unterkunft oder Strecke');
    await post(`/api/v1/trips/${trip.id}/routes`, flight);
    expect((await post<TripDto>(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).status).toBe('BOOKED');

    const gone = await plannedTrip('Weg damit');
    await post(`/api/v1/trips/${gone.id}/routes`, flight);
    await mockRequest(`/api/v1/trips/${gone.id}`, { method: 'DELETE' });
    await expect(mockRequest<RouteDto[]>(`/api/v1/trips/${gone.id}/routes`)).rejects.toThrow('Trip nicht gefunden');
  });
});

describe('Mock-Backend: Aktivitäten je Reisetag (#23)', () => {
  const base = { title: 'Kajaktour', category: 'EXCURSION' as const };
  async function newTrip() {
    const trip = await post<TripDto>('/api/v1/trips', { title: 'Städtetrip' });
    await put(`/api/v1/trips/${trip.id}`, { title: 'Städtetrip', startDate: '2027-05-01', endDate: '2027-05-03' });
    return { trip, root: `/api/v1/trips/${trip.id}/activities` };
  }

  it('legt an, sortiert den Tagesplan und ordnet Ideen um', async () => {
    const { root } = await newTrip();
    const idea = await post<ActivityDto>(root, { ...base, date: '2027-05-02' });
    const timed = await post<ActivityDto>(root, { ...base, title: 'Dom besichtigen', date: '2027-05-02', startTime: '10:00:00' });
    const second = await post<ActivityDto>(root, { ...base, title: 'Eis essen', date: '2027-05-02' });
    expect([idea.position, timed.position, second.position]).toEqual([0, 1, 2]);
    const day = (await mockRequest<ActivityDto[]>(root)).filter((a) => a.date === '2027-05-02');
    expect(day.map((a) => a.id)).toEqual([timed.id, idea.id, second.id]);

    const moved = await put<ActivityDto[]>(`${root}/order`, { date: '2027-05-02', ids: [timed.id, second.id, idea.id] });
    expect(moved.map((a) => a.id)).toEqual([timed.id, second.id, idea.id]);
    expect(moved.map((a) => a.position)).toEqual([0, 1, 2]);
    await expect(put(`${root}/order`, { date: '2027-05-02', ids: [timed.id] })).rejects.toThrow('Die Reihenfolge passt nicht');
  });

  it('lehnt Daten außerhalb des Reisezeitraums ab und rechnet Fremdwährung um', async () => {
    const { root } = await newTrip();
    await expect(post(root, { ...base, date: '2027-05-04' })).rejects.toThrow('liegt nicht im Reisezeitraum');
    await expect(post(root, { ...base, date: '2027-05-02', amount: 4500, currency: 'NOK' })).rejects.toThrow('fehlt der Kurs');
    await expect(post(root, { ...base, date: '2027-05-02', amount: 4500, currency: 'EUR', exchangeRate: 2 })).rejects.toThrow('Kurs 1');
    // dieselben Zahlen wie TripsFlowIT: 4.500 NOK zu 0,085 sind 382,50 EUR
    const priced = await post<ActivityDto>(root, { ...base, date: '2027-05-02', amount: 4500, currency: 'NOK', exchangeRate: 0.085 });
    expect(priced).toMatchObject({ currency: 'NOK', exchangeRate: 0.085, tripCurrency: 'EUR', amountInTripCurrency: 382.5 });
    expect((await post<ActivityDto>(root, { ...base, date: '2027-05-01', amount: 12.5 }))).toMatchObject({ currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 12.5 });
  });

  it('verschiebt auf einen anderen Tag ans Ende, behält Anlegezeitpunkt und löscht', async () => {
    const { root } = await newTrip();
    const a = await post<ActivityDto>(root, { ...base, date: '2027-05-01' });
    const b = await post<ActivityDto>(root, { ...base, title: 'Zweites', date: '2027-05-01' });
    expect(b.position).toBe(1);
    const moved = await put<ActivityDto>(`${root}/${a.id}`, { ...base, date: '2027-05-03' });
    expect(moved).toMatchObject({ id: a.id, date: '2027-05-03', position: 0, createdAt: a.createdAt });
    await mockRequest(`${root}/${b.id}`, { method: 'DELETE' });
    await expect(put(`${root}/${b.id}`, { ...base, date: '2027-05-01' })).rejects.toThrow('nicht gefunden');
    expect((await mockRequest<ActivityDto[]>(root)).map((x) => x.id)).toEqual([a.id]);
  });

  it('vergibt nach einem Löschen keine doppelte Position (Review zu PR #49)', async () => {
    const { root } = await newTrip();
    const a = await post<ActivityDto>(root, { ...base, date: '2027-05-02' });
    const b = await post<ActivityDto>(root, { ...base, date: '2027-05-02' });
    const c = await post<ActivityDto>(root, { ...base, date: '2027-05-02' });
    expect([a.position, b.position, c.position]).toEqual([0, 1, 2]);
    await mockRequest(`${root}/${b.id}`, { method: 'DELETE' });
    expect((await post<ActivityDto>(root, { ...base, date: '2027-05-02' })).position).toBe(3);
    // auf einen anderen Tag verschoben: hinter die höchste Position, die dort noch vergeben ist
    const other = await post<ActivityDto>(root, { ...base, date: '2027-05-01' });
    const otherGone = await post<ActivityDto>(root, { ...base, date: '2027-05-01' });
    expect([other.position, otherGone.position]).toEqual([0, 1]);
    await mockRequest(`${root}/${otherGone.id}`, { method: 'DELETE' });
    const last = await post<ActivityDto>(root, { ...base, date: '2027-05-03' });
    const moved = await put<ActivityDto>(`${root}/${last.id}`, { ...base, date: '2027-05-01' });
    expect(moved.position).toBe(1);
    expect((await mockRequest<ActivityDto[]>(root)).filter((x) => x.date === '2027-05-01').map((x) => x.position)).toEqual([0, 1]);
  });

  it('löscht die Aktivitäten mit der Reise', async () => {
    const { trip, root } = await newTrip();
    await post(root, { ...base, date: '2027-05-01' });
    await mockRequest(`/api/v1/trips/${trip.id}`, { method: 'DELETE' });
    await expect(mockRequest<ActivityDto[]>(root)).rejects.toThrow('Trip nicht gefunden');
  });
});

describe('Mock-Backend: Kosten je Buchung (#26)', () => {
  const base = '/api/v1/trips/t1/budget';

  it('rechnet Summen je Kategorie und in Reiserwährung, Fristen sind die offenen Zahlungen', async () => {
    const budget = await mockRequest<BudgetDto>(base);
    expect(budget.items.map((i) => i.title)).toEqual([MIGRATED_TITLE, 'Flüge Porto', 'Surfkurs']);
    // 250 USD × 0,92 = 230 EUR, davon 100 USD = 92 EUR bezahlt
    const surf = budget.items[2];
    expect(surf.totalInTripCurrency).toBe(230);
    expect(surf.paidInTripCurrency).toBe(92);
    expect(surf.openInTripCurrency).toBe(138);
    expect(surf.nextDueAmountInTripCurrency).toBe(138);
    expect(budget.total).toEqual({ estimated: 2210, booked: 476, total: 2206, paid: 568, open: 1638 });
    expect(budget.categories.map((c) => c.category)).toEqual(['TRANSPORT', 'ACTIVITY', 'OTHER']);
    expect(budget.categories.find((c) => c.category === 'OTHER')?.open).toBe(1500);
    expect(openPayments(budget).map((p) => p.amountInTripCurrency)).toEqual([300, 138, 1200]);
  });

  it('legt Positionen an, ersetzt sie und rechnet „bezahlt bleibt bezahlt“ mit', async () => {
    const created = await post<CostItemDto>(`${base}/items`, {
      category: 'ACCOMMODATION', title: 'Ferienhaus', estimate: 1000,
      payments: [{ date: '2027-01-10', amount: 200 }, { date: '2027-03-01', amount: 800 }],
    });
    expect(created.position).toBe(3);
    expect(created.exchangeRate).toBe(1);
    expect(created.openInTripCurrency).toBe(1000);

    const replaced = await put<CostItemDto>(`${base}/items/${created.id}`, markPaymentPaid(created, created.payments[0].id, '2027-01-08', 'u-anna')!);
    expect(replaced.payments[0]).toMatchObject({ paidOn: '2027-01-08', paidBy: 'u-anna' });
    expect(replaced.payments[1].paidOn).toBeNull();
    expect(replaced.paidInTripCurrency).toBe(200);
    expect(replaced.openInTripCurrency).toBe(800);
    expect(replaced.nextDueAmountInTripCurrency).toBe(800);

    await mockRequest(`${base}/items/${created.id}`, { method: 'DELETE' });
    expect((await mockRequest<BudgetDto>(base)).items.some((i) => i.id === created.id)).toBe(false);
    await expect(mockRequest(`${base}/items/${created.id}`, { method: 'DELETE' })).rejects.toThrow('nicht gefunden');
  });

  it('vergibt nach dem Löschen keine doppelte Position (Review zu PR #52)', async () => {
    const first = await post<CostItemDto>(`${base}/items`, { category: 'OTHER', title: 'A', estimate: 10 });
    const second = await post<CostItemDto>(`${base}/items`, { category: 'OTHER', title: 'B', estimate: 10 });
    expect([first.position, second.position]).toEqual([3, 4]);

    await mockRequest(`${base}/items/${first.id}`, { method: 'DELETE' });
    // die Anzahl ist 4, die höchste Position aber 4 – die nächste ist 5
    const third = await post<CostItemDto>(`${base}/items`, { category: 'OTHER', title: 'C', estimate: 10 });
    expect(third.position).toBe(5);
    expect((await mockRequest<BudgetDto>(base)).items.map((i) => i.position)).toEqual([0, 1, 2, 4, 5]);
    // wieder aufräumen: spätere Tests („Wer trägt was“, Fristen) rechnen mit dem Ausgangsbestand
    for (const id of [second.id, third.id]) await mockRequest(`${base}/items/${id}`, { method: 'DELETE' });
  });

  it('Betrachter lesen das Budget, ändern dürfen es nur OWNER und EDITOR', async () => {
    await expect(mockRequest<BudgetDto>('/api/v1/trips/t2/budget')).resolves.toEqual({
      items: [], total: { estimated: 0, booked: 0, total: 0, paid: 0, open: 0 }, categories: [],
    });
    await expect(post('/api/v1/trips/t2/budget/items', { category: 'OTHER', title: 'Keine Chance', estimate: 10 }))
      .rejects.toThrow('EDITOR oder OWNER');
  });
});

describe('Mock-Backend: Fristen (#22)', () => {
  const list = (tripId: string) => mockRequest<DeadlinesDto>(`/api/v1/trips/${tripId}/deadlines`);
  const done = (ref: string, value: boolean, tripId = 't1') =>
    put<DeadlinesDto>(`/api/v1/trips/${tripId}/deadlines/${ref}`, { done: value });
  const settings = (days: number[], tripId = 't1') =>
    put<DeadlinesDto>(`/api/v1/trips/${tripId}/deadlines/settings`, { daysBefore: days });

  it('sammelt Zahlungen, gebuchte Unterkünfte und Flüge – bezahlte Zahlungen als erledigt', async () => {
    const t1 = await list('t1');
    expect(t1.reminderDays).toEqual([7, 2]); // Standard: 7 und 2 Tage vorher
    const byRef = Object.fromEntries(t1.deadlines.map((d) => [d.referenceId, d]));
    expect(byRef.z3).toMatchObject({ kind: 'BUDGET_PAYMENT', title: 'Flüge Porto', amountInTripCurrency: 476, status: 'DONE', doneBySource: true });
    expect(byRef.z4.amountInTripCurrency).toBe(92); // 100 USD × 0,92
    expect(byRef.z1).toMatchObject({ status: 'OPEN', doneOn: null, doneBySource: false });
    expect(byRef.r1).toMatchObject({ kind: 'ROUTE_BOARDING', title: 'Flug HAM → LIS (TP 573)', amountInTripCurrency: null });
    expect(Object.values(byRef).some((d) => d.kind.startsWith('ACCOMMODATION'))).toBe(false); // nichts gebucht in t1
    expect([...t1.deadlines].map((d) => d.dueOn)).toEqual([...t1.deadlines].map((d) => d.dueOn).sort());

    const t3 = await list('t3');
    const fjordhus = t3.deadlines.filter((d) => d.kind.startsWith('ACCOMMODATION'));
    // An- und Restzahlung der Unterkunft sind keine eigenen Fristen mehr: Zahlungen kommen aus dem Budget (Review zu PR #56)
    expect(fjordhus.map((d) => d.kind)).toEqual(['ACCOMMODATION_CANCELLATION', 'ACCOMMODATION_CHECKIN']); // nach Datum
    expect(fjordhus.every((d) => d.title === 'Fjordhus Bergen' && d.referenceId === 'a4')).toBe(true);
    expect(fjordhus.find((d) => d.kind === 'ACCOMMODATION_CHECKIN')).toMatchObject({ amountInTripCurrency: null, status: 'OPEN' });
    expect(fjordhus.find((d) => d.kind === 'ACCOMMODATION_CANCELLATION')?.amountInTripCurrency).toBeCloseTo(756.5, 2); // 8900 NOK × 0,085
    expect(t3.deadlines.some((d) => d.title === 'Hyttelaget')).toBe(false); // nur eine Beobachtung, keine Termine
  });

  it('setzt und nimmt das Häkchen; vom Fachmodul Erledigte bleiben dort', async () => {
    const after = await done('BUDGET_PAYMENT/z1', true);
    expect(after.deadlines.find((d) => d.referenceId === 'z1')).toMatchObject({ status: 'DONE', doneOn: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/), doneBySource: false });
    expect((await done('BUDGET_PAYMENT/z1', false)).deadlines.find((d) => d.referenceId === 'z1')?.status).toBe('OPEN');
    await expect(done('BUDGET_PAYMENT/z3', false)).rejects.toThrow('Fachmodul');
    await expect(done('BUDGET_PAYMENT/zzz', true)).rejects.toThrow('nicht gefunden');
  });

  it('prüft die Erinnerungs-Abstände wie das Backend und lässt Betrachter nur lesen', async () => {
    expect((await settings([14, 3, 7])).reminderDays).toEqual([14, 7, 3]);
    await expect(settings([7, 7])).rejects.toThrow('doppelt');
    await expect(settings([])).rejects.toThrow('Mindestens');
    await expect(settings([0])).rejects.toThrow('zwischen 1 und 365');
    expect((await list('t1')).reminderDays).toEqual([14, 7, 3]);
    // t2: „ich“ bin dort VIEWER
    await expect(settings([5], 't2')).rejects.toThrow('EDITOR oder OWNER');
    await expect(done('ROUTE_BOARDING/r8', true, 't2')).rejects.toThrow('EDITOR oder OWNER');
    const t2 = await list('t2');
    expect(t2.reminderDays).toEqual([7, 2]); // die Ablehnung hat nichts gespeichert
    expect(t2.deadlines.length).toBeGreaterThan(0); // der Flug der Reise (andere Tests legen weitere an)
    expect(t2.deadlines.every((d) => d.kind === 'ROUTE_BOARDING')).toBe(true);
  });

  it('bündelt die Übersicht nach Reise, die mit der frühesten offenen Frist zuerst, und räumt mit der Reise auf', async () => {
    await done('ACCOMMODATION_CANCELLATION/a4', true, 't3');
    const all = await mockRequest<DeadlineOverviewDto>('/api/v1/deadlines');
    const seeded = all.trips.filter((g) => ['t1', 't2', 't3'].includes(g.tripId)); // andere Tests legen weitere Reisen an
    expect(seeded.map((g) => [g.tripId, g.editable])).toEqual([['t2', false], ['t1', true], ['t3', true]]); // früheste offene zuerst, t2 nur lesen
    expect(seeded[0].deadlines.every((d) => d.tripId === 't2' && d.status !== 'DONE')).toBe(true);
    expect(seeded[2].deadlines.find((d) => d.kind === 'ACCOMMODATION_CANCELLATION')?.status).toBe('DONE');

    const trip = await post<TripDto>('/api/v1/trips', { title: 'Weg damit' });
    await post(`/api/v1/trips/${trip.id}/budget/items`, { category: 'OTHER', title: 'Mietwagen', estimate: 50, payments: [{ date: '2027-01-05', amount: 50 }] });
    await done('BUDGET_PAYMENT/' + (await list(trip.id)).deadlines[0].referenceId, true, trip.id);
    await settings([3], trip.id);
    await mockRequest(`/api/v1/trips/${trip.id}`, { method: 'DELETE' });
    await expect(list(trip.id)).rejects.toThrow('Trip nicht gefunden');
  });
});

describe('Mock-Backend: Kosten verteilen (#27)', () => {
  const base = '/api/v1/trips/t1';
  const costSplit = () => mockRequest<CostSplitDto>(`${base}/cost-split`);
  const sum = (values: number[]) => Math.round(values.reduce((s, v) => s + v, 0) * 100) / 100;
  const diff = (split: CostSplitDto, userId: string) => split.persons.find((p) => p.userId === userId)!.difference;

  it('rechnet Soll, gezahlt, offen und Differenz je Person über Budget und Ausgaben – Differenzen zusammen null', async () => {
    const split = await costSplit();
    expect(split.currency).toBe('EUR');
    expect(split.persons.map((p) => p.userId)).toEqual(['u-anna', 'u-ben', 'u-clara']);
    expect(split.persons.map((p) => [p.userId, p.share, p.paid, p.open, p.difference, p.savingsTarget])).toEqual([
      ['u-anna', 1000.26, 420, 592, 11.74, 592],
      ['u-ben', 923.58, 664.5, 546, 286.92, 546],
      ['u-clara', 798.66, 0, 500, -298.66, 798.66],
    ]);
    expect(sum(split.persons.map((p) => p.difference))).toBe(0);
    expect(sum(split.persons.map((p) => p.share))).toBe(2722.5);
    expect(split.transfers).toEqual([
      { from: 'u-clara', to: 'u-ben', amount: 286.92 }, { from: 'u-clara', to: 'u-anna', amount: 11.74 },
    ]);
    // Sparvorschlag bis zum Reisebeginn in gleichen Raten
    expect(split.persons.map((p) => p.savingsDeadline)).toEqual([split.persons[0].savingsDeadline, split.persons[0].savingsDeadline, split.persons[0].savingsDeadline]);
    expect(split.persons[0].savingsRate).not.toBeNull();
  });

  it('eine Ausgleichs-Überweisung ist eine Ausgabe des Schuldners für den Empfänger und verkürzt die Liste', async () => {
    const before = await costSplit();
    const transfer = before.transfers[0];
    await post(`${base}/expenses`, { payerId: transfer.from, amount: transfer.amount, description: 'Ausgleich', participants: [transfer.to] });
    const after = await costSplit();
    expect(Math.round((diff(after, transfer.from) - diff(before, transfer.from)) * 100) / 100).toBe(transfer.amount);
    expect(after.transfers).toEqual(before.transfers.slice(1));
    expect(after.persons.map((p) => p.difference)).toEqual([11.74, 0, -11.74]);
    await mockRequest(`${base}/expenses/${(await mockRequest<CostItemDto[]>(`${base}/expenses`)).at(-1)!.id}`, { method: 'DELETE' });
  });

  it('Anteile an einer Position gelten sofort und nur für Teilnehmer', async () => {
    await expect(post(`${base}/budget/items`, {
      category: 'OTHER', title: 'Fremder Anteil', estimate: 100, splitMode: 'SHARES', shares: [{ userId: 'u-daniel', weight: 1 }],
    })).rejects.toThrow('Teilnehmer der Reise');
    await expect(post(`${base}/budget/items`, { category: 'OTHER', title: 'Kein Anteil', estimate: 100, splitMode: 'SHARES', shares: [] }))
      .rejects.toThrow('mindestens ein Teilnehmer');
    await expect(post(`${base}/budget/items`, {
      category: 'OTHER', title: 'Zu viel', estimate: 100, splitMode: 'SHARES', shares: [{ userId: 'u-anna', weight: 1001 }],
    })).rejects.toThrow('1 bis 1000');

    const before = await costSplit();
    const created = await post<CostItemDto>(`${base}/budget/items`, {
      category: 'OTHER', title: 'Nur für Anna und Ben', estimate: 300, splitMode: 'SHARES',
      shares: [{ userId: 'u-anna', weight: 2 }, { userId: 'u-ben', weight: 1 }],
    });
    expect(created.splitMode).toBe('SHARES');
    expect(created.shares).toEqual([{ userId: 'u-anna', weight: 2 }, { userId: 'u-ben', weight: 1 }]);
    const after = await costSplit();
    expect(after.persons.map((p) => p.share - before.persons.find((b) => b.userId === p.userId)!.share)).toEqual([200, 100, 0]);
    expect(sum(after.persons.map((p) => p.difference))).toBe(0);

    // zurück auf gleichmäßig: ohne die Felder ersetzt der Server die Verteilung
    const { splitMode: _mode, shares: _shares, ...plain } = created;
    const replaced = await put<CostItemDto>(`${base}/budget/items/${created.id}`, {
      category: plain.category, title: plain.title, estimate: plain.estimate, payments: [],
    });
    expect(replaced.splitMode).toBe('EQUAL');
    expect(replaced.shares).toEqual([]);
    const equal = await costSplit();
    expect(equal.persons.map((p) => p.share - before.persons.find((b) => b.userId === p.userId)!.share)).toEqual([100, 100, 100]);
    await mockRequest(`${base}/budget/items/${created.id}`, { method: 'DELETE' });
  });
});

describe('Mock-Backend: Web Push (#28)', () => {
  const list = () => mockRequest<PushSubscriptionDto[]>('/api/v1/push/subscriptions');
  const register = (endpoint: string, userAgent: string) =>
    put<PushSubscriptionDto>('/api/v1/push/subscriptions', { endpoint, userAgent });

  it('der Schlüssel ist öffentlich, Geräte gehören dem angemeldeten Nutzer und ein Endpunkt wird ersetzt, nicht verdoppelt', async () => {
    const key = await mockRequest<{ publicKey: string }>('/api/v1/push/key');
    expect(key.publicKey).toMatch(/^[A-Za-z0-9_-]+$/);

    const first = await register('https://push.example/phone', 'Safari · iPhone');
    expect(first.endpoint).toBe('https://push.example/phone');
    expect(first.userAgent).toBe('Safari · iPhone');
    expect(first.lastSuccessAt).toBeNull();
    expect(first.createdAt).toMatch(/^\d{4}-\d{2}-\d{2}T/);

    const again = await register('https://push.example/phone', 'Chrome · Desktop');
    expect(again.userAgent).toBe('Chrome · Desktop');
    expect((await list()).filter((d) => d.endpoint === 'https://push.example/phone')).toHaveLength(1);

    await register('https://push.example/tablet', 'Chrome · Tablet');
    expect((await list()).length).toBeGreaterThanOrEqual(2);

    await mockRequest('/api/v1/push/subscriptions', { method: 'DELETE', body: JSON.stringify({ endpoint: 'https://push.example/phone' }) });
    expect((await list()).map((d) => d.endpoint)).not.toContain('https://push.example/phone');
    // ein schon entferntes Gerät noch einmal abzumelden ist kein Fehler
    await mockRequest('/api/v1/push/subscriptions', { method: 'DELETE', body: JSON.stringify({ endpoint: 'https://push.example/phone' }) });

    const test = await post<{ sent: number; failed: number }>('/api/v1/push/test', {});
    expect(test.failed).toBe(0);
    expect(test.sent).toBe((await list()).length);
  });

  it('Push ist je Reise an, bis der Teilnehmer es für diese Reise ausschaltet – und nur für seine Reisen', async () => {
    const trip = await post('/api/v1/trips', { title: 'Push-Reise' });
    const settings = `/api/v1/trips/${trip.id}/notifications/settings`;
    expect((await mockRequest<NotificationSettingsDto>(settings)).enabled).toBe(true);

    expect((await put<NotificationSettingsDto>(settings, { enabled: false })).enabled).toBe(false);
    expect((await mockRequest<NotificationSettingsDto>(settings)).enabled).toBe(false);

    // die Einstellung hängt an der Reise, nicht am Nutzer
    const other = await post('/api/v1/trips', { title: 'Andere Reise' });
    expect((await mockRequest<NotificationSettingsDto>(`/api/v1/trips/${other.id}/notifications/settings`)).enabled).toBe(true);

    await expect(mockRequest<NotificationSettingsDto>('/api/v1/trips/gibt-es-nicht/notifications/settings')).rejects.toThrow('nicht gefunden');
    await expect(put<NotificationSettingsDto>(settings, { enabled: true })).resolves.toEqual({ enabled: true });
  });
});

describe('Mock-Backend: Urlaubstage (#33)', () => {
  // eigenes Jahr, damit die Reisen und Einträge der anderen Tests hier nicht hineinrechnen
  const YEAR = 2033;
  const base = `/api/v1/leave/years/${YEAR}`;
  const get = <T>(path: string) => mockRequest<T>(path);

  it('rechnet ohne Einstellungen mit 30 Urlaubstagen und bundesweiten Feiertagen, gespeicherte Einstellungen gelten danach', async () => {
    const before = await get<YearLeaveDto>(base);
    expect(before.year).toBe(YEAR);
    expect(before.settingsConfigured).toBe(false);
    expect(before.settings).toEqual({ year: YEAR, allowanceDays: 30, workingDays: [1, 2, 3, 4, 5], subdivision: null });
    expect(before.summary).toEqual({ allowanceDays: 30, fromTrips: 0, ownEntries: 0, plannedTotal: 0, remaining: 30 });
    expect(before.note).toContain('Noch keine Einstellungen');
    expect(before.trips).toEqual([]);

    const saved = await put<LeaveSettingsDto>(`${base}/settings`, { allowanceDays: 28, workingDays: [5, 1, 2, 3, 4], subdivision: ' NW ' });
    expect(saved).toEqual({ year: YEAR, allowanceDays: 28, workingDays: [1, 2, 3, 4, 5], subdivision: 'nw' });
    const after = await get<YearLeaveDto>(base);
    expect(after.settingsConfigured).toBe(true);
    expect(after.settings.subdivision).toBe('nw');
    expect(after.note).toBeNull();
    expect(after.summary.remaining).toBe(28);

    // was das Backend mit 422 ablehnt, lehnt der Mock mit derselben Meldung ab
    await expect(put(`${base}/settings`, { allowanceDays: 400, workingDays: [1], subdivision: null })).rejects.toThrow('Das Urlaubskontingent muss zwischen 0 und 366 Tagen liegen.');
    await expect(put(`${base}/settings`, { allowanceDays: 30, workingDays: [], subdivision: null })).rejects.toThrow('workingDays fehlt');
    await expect(put(`${base}/settings`, { allowanceDays: 30, workingDays: [1], subdivision: 'xx' })).rejects.toThrow('Unbekannte Feiertagsregion: xx');
    await expect(get('/api/v1/leave/years/1999')).rejects.toThrow('Das Jahr muss zwischen 2000 und 2100 liegen.');
  });

  it('führt eigene Einträge nach Datum, zählt Urlaubstage – nicht Sperrtage – und löscht wieder', async () => {
    const blocked = await post<LeaveEntryDto>('/api/v1/leave/entries', { date: `${YEAR}-05-04`, kind: 'BLOCKED', note: 'Projektabschluss' });
    const leave = await post<LeaveEntryDto>('/api/v1/leave/entries', { date: `${YEAR}-05-07`, kind: 'LEAVE', note: 'Brückentag nach Himmelfahrt' });
    expect(blocked).toEqual({ id: expect.any(String), date: `${YEAR}-05-04`, kind: 'BLOCKED', note: 'Projektabschluss' });
    expect(leave.note).toBe('Brückentag nach Himmelfahrt');

    const entries = await get<LeaveEntryDto[]>(`${base}/entries`);
    expect(entries.map((e) => [e.date, e.kind])).toEqual([[`${YEAR}-05-04`, 'BLOCKED'], [`${YEAR}-05-07`, 'LEAVE']]);

    const year = await get<YearLeaveDto>(base);
    expect(year.entries).toHaveLength(2);
    expect(year.summary).toEqual({ allowanceDays: 28, fromTrips: 0, ownEntries: 1, plannedTotal: 1, remaining: 27 });

    await expect(post('/api/v1/leave/entries', { date: `${YEAR}-05-07`, kind: 'LEAVE' })).rejects.toThrow();
    await expect(post('/api/v1/leave/entries', { date: 'kein-datum', kind: 'LEAVE' })).rejects.toThrow('date fehlt.');
    await expect(post('/api/v1/leave/entries', { date: `${YEAR}-05-08`, kind: 'URLAUB' })).rejects.toThrow('kind fehlt: LEAVE oder BLOCKED.');
    await expect(post('/api/v1/leave/entries', { date: `${YEAR}-05-08`, kind: 'LEAVE', note: 'x'.repeat(501) })).rejects.toThrow('Der Hinweis darf höchstens 500 Zeichen lang sein.');

    await mockRequest(`/api/v1/leave/entries/${blocked.id}`, { method: 'DELETE' });
    expect((await get<LeaveEntryDto[]>(`${base}/entries`)).map((e) => e.id)).toEqual([leave.id]);
  });

  it('empfiehlt Blöcke im Budget, nie überlappend, und prüft die Parameter', async () => {
    const plan = await get<LeaveRecommendationDto>(`${base}/recommendations?days=10&blocks=2`);
    expect(plan.blocksRequested).toBe(2);
    expect(plan.proposals).toHaveLength(2);
    expect(plan.proposals.reduce((n, p) => n + p.leaveDays, 0)).toBe(10);
    expect(plan.proposals[0].startDate < plan.proposals[1].startDate || plan.proposals[1].startDate < plan.proposals[0].startDate).toBe(true);
    const [a, b] = [...plan.proposals].sort((x, y) => x.startDate.localeCompare(y.startDate));
    expect(a.endDate < b.startDate).toBe(true);
    for (const p of plan.proposals) {
      expect(p.endDate >= p.startDate).toBe(true);
      expect(p.freeDaysPerLeaveDay).toBeCloseTo(Math.round((p.freeDays / p.leaveDays) * 100) / 100, 2);
    }

    // ohne days: das Restkontingent; ein Block
    const remaining = (await get<YearLeaveDto>(base)).summary.remaining;
    const single = await get<LeaveRecommendationDto>(`${base}/recommendations`);
    expect(single.daysRequested).toBe(remaining);
    expect(single.blocksRequested).toBe(1);
    expect(single.proposals.length).toBeGreaterThan(0);
    // bei einem Block sind die weiteren Vorschläge Alternativen – keiner braucht mehr Tage als das Kontingent
    for (const p of single.proposals) expect(p.leaveDays).toBeLessThanOrEqual(remaining);

    await expect(get(`${base}/recommendations?blocks=0`)).rejects.toThrow('Blöcke: 1 bis 4.');
    await expect(get(`${base}/recommendations?days=-1`)).rejects.toThrow('days darf nicht negativ sein.');
  });

  it('zeigt die Urlaubstage je möglichem Zeitraum einer Reise und die des festen Zeitraums', async () => {
    const fixed = await post('/api/v1/trips', { title: 'Portugal, fest', startDate: '2027-06-14', endDate: '2027-06-18' });
    await post(`/api/v1/trips/${fixed.id}/status`, { status: 'RESERVED' });
    const fixedCost = await get<TripLeaveCostDto>(`/api/v1/leave/trips/${fixed.id}`);
    expect(fixedCost.fixedLeaveDays).toBe(5); // Mo 14.6. bis Fr 18.6.2027
    expect(fixedCost.workingDays).toEqual([1, 2, 3, 4, 5]);
    expect(fixedCost.subdivision).toBeNull();
    expect(fixedCost.periods).toEqual([expect.objectContaining({ startDate: '2027-06-14', endDate: '2027-06-18', leaveDays: 5, preferred: true, cheapest: true })]);

    // Idee mit zwei Möglichkeiten: Pfingstmontag 17.5. macht den Mai-Zeitraum zum sparsamsten
    const idea = await post('/api/v1/trips', { title: 'Portugal, irgendwann' });
    await post(`/api/v1/trips/${idea.id}/periods`, { startDate: '2027-05-15', endDate: '2027-05-23' });
    await post(`/api/v1/trips/${idea.id}/periods`, { startDate: '2027-06-12', endDate: '2027-06-18' });
    const ideaCost = await get<TripLeaveCostDto>(`/api/v1/leave/trips/${idea.id}`);
    expect(ideaCost.fixedLeaveDays).toBeNull();
    expect(ideaCost.periods.map((p) => [p.leaveDays, p.cheapest])).toEqual([[4, true], [5, false]]);

    // eine Idee zählt nicht als verplant, die reservierte Reise schon
    const planned = await get<YearLeaveDto>('/api/v1/leave/years/2027');
    expect(planned.trips.map((t) => [t.title, t.leaveDays])).toContainEqual(['Portugal, fest', 5]);
    expect(planned.trips.map((t) => t.title)).not.toContain('Portugal, irgendwann');

    await expect(get('/api/v1/leave/trips/gibt-es-nicht')).rejects.toThrow('Trip nicht gefunden.');
  });
});
