// Mock-Backend im Browser (VITE_AUTH_MODE=mock): Beispieldaten für Entwicklung und Screenshots.
// Trip „t1": ich bin Owner · Trip „t2": ich bin nur Betrachter.
import type {
  AccommodationOptionDto, AccommodationOptionInput, BalanceDto, ExpenseDto, HolidayDto, InvitationDto, MeDto,
  OptionStatus, PackingItemDto, ParticipantDto, Role, SavingsPlanDto, SettlementDto, StayDetailsDto, TripDto, TripPeriodDto,
  TripStatus,
} from '../api/client';
import { byPosition, checkedPrice, checkedStay, withPrices, type ComputedPrices } from '../lib/accommodation';
import { nextStatuses } from '../lib/tripStatus';

const ME = 'u-anna';
const NAMES: Record<string, string> = { 'u-anna': 'Anna Keller', 'u-ben': 'Ben Roth', 'u-clara': 'Clara Vogt' };

function plusDays(n: number): string {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const trips: TripDto[] = [
  {
    id: 't1', title: 'Portugal 2027', destination: 'Algarve, Portugal', latitude: 37.0194, longitude: -7.9304, startDate: plusDays(64), endDate: plusDays(78),
    status: 'PLANNED', currency: 'EUR', organizerId: ME, periods: [],
    paymentTerms: { depositAmount: 300, depositPercent: 20, depositDueDate: plusDays(20), balanceAmount: 1200, balanceDueDate: plusDays(50) },
  },
  {
    id: 't2', title: 'Wochenende in Wien', destination: 'Wien, Österreich', latitude: 48.2085, longitude: 16.3721, startDate: plusDays(12), endDate: plusDays(14),
    status: 'IDEA', currency: 'EUR', organizerId: 'u-ben', paymentTerms: {},
    periods: [{ id: 'po1', startDate: plusDays(12), endDate: plusDays(14), preferred: true }],
  },
  {
    // Idee mit mehreren möglichen Zeiträumen (#17): der bevorzugte ist der Zeitraum der Reise
    id: 't3', title: 'Norwegen im Sommer', destination: 'Bergen, Norwegen', latitude: 60.392, longitude: 5.322, startDate: plusDays(96), endDate: plusDays(108),
    status: 'IDEA', currency: 'EUR', organizerId: ME, paymentTerms: {},
    periods: [
      { id: 'po2', startDate: plusDays(96), endDate: plusDays(108), preferred: true },
      { id: 'po3', startDate: plusDays(124), endDate: plusDays(133), preferred: false },
      { id: 'po4', startDate: plusDays(160), endDate: plusDays(169), preferred: false },
    ],
  },
];
const participants: Record<string, ParticipantDto[]> = {
  t1: [
    { tripId: 't1', userId: ME, role: 'OWNER', displayName: NAMES[ME] },
    { tripId: 't1', userId: 'u-ben', role: 'EDITOR', displayName: NAMES['u-ben'] },
    { tripId: 't1', userId: 'u-clara', role: 'VIEWER', displayName: NAMES['u-clara'] },
  ],
  t2: [
    { tripId: 't2', userId: 'u-ben', role: 'OWNER', displayName: NAMES['u-ben'] },
    { tripId: 't2', userId: ME, role: 'VIEWER', displayName: NAMES[ME] },
  ],
  t3: [{ tripId: 't3', userId: ME, role: 'OWNER', displayName: NAMES[ME] }],
};
const expenses: Record<string, ExpenseDto[]> = {
  t1: [
    { id: 'e1', payerId: ME, amount: 420, description: 'Ferienhaus Anzahlung', date: plusDays(-10), participants: [ME, 'u-ben', 'u-clara'] },
    { id: 'e2', payerId: 'u-ben', amount: 96.5, description: 'Mietwagen', date: plusDays(-4), participants: [ME, 'u-ben'] },
  ],
  t2: [],
};
const packing: Record<string, PackingItemDto[]> = {
  t1: [
    { id: 'p1', text: 'Reisepass', checked: true },
    { id: 'p2', text: 'Sonnencreme', checked: true },
    { id: 'p3', text: 'Badesachen', checked: false },
    { id: 'p4', text: 'Ladekabel', checked: false },
  ],
  t2: [],
};
/** Unterbringung ohne Angaben – so antwortet das Backend für Optionen ohne Zeitraum. */
const STAY_NONE: StayDetailsDto = {
  checkInDate: null, checkInTime: null, checkOutDate: null, checkOutTime: null, address: null, bookingReference: null,
  contactName: null, contactPhone: null, contactEmail: null,
};

// Unterkunfts-Optionen (#19): t1 Portugal (alles Euro), t3 Norwegen (Krone mit erfasstem Kurs), t2 nur ansehen.
// In Norwegen ist das Fjordhus schon gebucht (#20): mit Unterbringung für die ersten Nächte, der Rest ist offen.
const accommodation: Record<string, AccommodationOptionDto[]> = {
  t1: [
    seedOption('a1', 't1', 'Casa da Praia', {
      placeName: 'Ferragudo, Algarve', latitude: 37.1187, longitude: -8.5186, link: 'https://example.test/casa-da-praia',
      amount: 98, priceUnit: 'PER_NIGHT', nights: 14, freeCancellationUntil: plusDays(40), board: 'NONE',
      notes: 'Appartement mit Meerblick, 10 Minuten zum Strand', status: 'FAVORITE',
      stay: {
        checkInDate: plusDays(64), checkInTime: '15:00', checkOutDate: plusDays(78), checkOutTime: '10:00',
        address: 'Rua do Porto 12, Ferragudo', bookingReference: 'ALG-2027-4821', contactName: 'Marta Silva',
        contactPhone: '+351 912 345 678', contactEmail: 'reservas@casadapraia.pt',
      },
    }),
    seedOption('a2', 't1', 'Hotel Tivoria', {
      placeName: 'Carvoeiro', latitude: 37.0989, longitude: -8.4701, link: 'https://example.test/tivoria',
      amount: 1650, priceUnit: 'TOTAL', nights: 14, freeCancellationUntil: plusDays(30), board: 'BREAKFAST',
    }),
    seedOption('a3', 't1', 'Quinta do Sol', {
      amount: 2400, priceUnit: 'TOTAL', nights: 14, cancellationTerms: '20 % Anzahlung, nicht erstattbar',
      board: 'HALF_BOARD', status: 'DISCARDED',
    }),
  ],
  t3: [
    seedOption('a4', 't3', 'Fjordhus Bergen', {
      placeName: 'Bergen, Norwegen', latitude: 60.392, longitude: 5.322, link: 'https://example.test/fjordhus',
      amount: 8900, priceUnit: 'TOTAL', nights: 4, currency: 'NOK', exchangeRate: 0.085, freeCancellationUntil: plusDays(70),
      status: 'BOOKED',
      stay: {
        checkInDate: plusDays(96), checkInTime: '15:00', checkOutDate: plusDays(100), checkOutTime: '11:00',
        address: 'Nordnesbakken 3, 5005 Bergen', bookingReference: 'FH-88213', contactName: 'Ingrid Halvorsen',
        contactPhone: '+47 55 12 34 56', contactEmail: 'booking@fjordhus.no',
      },
    }),
    seedOption('a5', 't3', 'Hyttelaget', {
      amount: 1290, priceUnit: 'PER_NIGHT', nights: 12, currency: 'NOK', exchangeRate: 0.085,
      cancellationTerms: 'Festbuchung, keine Erstattung', status: 'FAVORITE',
    }),
  ],
  t2: [
    seedOption('a6', 't2', 'Hotel Sacher', { placeName: 'Wien, Österreich', amount: 690, priceUnit: 'TOTAL', nights: 2, board: 'BREAKFAST' }),
  ],
};

// Gespeicherte Reihenfolge (#20): Positionen in der Reihenfolge der Anlage, wie die Migration sie vergibt
for (const list of Object.values(accommodation)) list.forEach((o, i) => { o.position = i + 1; });

const savings: Record<string, SavingsPlanDto> = {
  t1: {
    id: 's1', tripId: 't1', userId: ME, targetAmount: 1500, deadline: plusDays(50), monthlyRate: 375,
    currency: 'EUR', savedAmount: 600, remaining: 900, progress: 0.4, goalReached: false,
  },
};
let seq = 100;

function balances(tripId: string): BalanceDto[] {
  const map = new Map<string, number>();
  for (const e of expenses[tripId] ?? []) {
    map.set(e.payerId, (map.get(e.payerId) ?? 0) + e.amount);
    for (const p of e.participants) map.set(p, (map.get(p) ?? 0) - e.amount / e.participants.length);
  }
  return [...map.entries()].map(([userId, b]) => ({ userId, balance: Math.round(b * 100) / 100 }));
}

function settlements(tripId: string): SettlementDto[] {
  const b = balances(tripId).map((x) => ({ ...x }));
  const out: SettlementDto[] = [];
  const debtors = b.filter((x) => x.balance < -0.004).sort((x, y) => x.balance - y.balance);
  const creditors = b.filter((x) => x.balance > 0.004).sort((x, y) => y.balance - x.balance);
  let i = 0, j = 0;
  while (i < debtors.length && j < creditors.length) {
    const amount = Math.min(-debtors[i].balance, creditors[j].balance);
    out.push({ from: debtors[i].userId, to: creditors[j].userId, amount: Math.round(amount * 100) / 100 });
    debtors[i].balance += amount;
    creditors[j].balance -= amount;
    if (debtors[i].balance > -0.004) i++;
    if (creditors[j].balance < 0.004) j++;
  }
  return out;
}

const fail: (msg: string) => never = (msg) => { throw new Error(msg); };

// --- mögliche Zeiträume (#17): gleiche Regeln wie das Backend (Trip, TripService) ---
const MAX_PERIODS = 12;
const PERIODS_LOCKED = 'Mögliche Zeiträume lassen sich nur bei Ideen und reservierten Reisen ändern.';

function periodOptions(trip: TripDto): TripPeriodDto[] {
  return (trip.periods ??= []);
}
/** Idee und reserviert: Start und Ende der Reise folgen dem bevorzugten Zeitraum (kein bevorzugter → kein Zeitraum). */
function syncPeriodFromPreferred(trip: TripDto) {
  if (trip.status !== 'IDEA' && trip.status !== 'RESERVED') return;
  const preferred = periodOptions(trip).find((p) => p.preferred);
  trip.startDate = preferred?.startDate;
  trip.endDate = preferred?.endDate;
}
function prefer(trip: TripDto, option: TripPeriodDto, preferred: boolean) {
  if (!preferred && trip.status === 'RESERVED' && option.preferred) {
    fail('Eine reservierte Reise braucht einen bevorzugten Zeitraum – markiere stattdessen einen anderen.');
  }
  if (preferred) for (const p of periodOptions(trip)) p.preferred = false;
  option.preferred = preferred;
  syncPeriodFromPreferred(trip);
}
function requireEditablePeriods(trip: TripDto) {
  if (trip.status !== 'IDEA' && trip.status !== 'RESERVED') fail(PERIODS_LOCKED);
}
/** PUT auf eine Idee oder reservierte Reise: der gewünschte Zeitraum wird ihr bevorzugter (passende Möglichkeit
 * oder neu/umdatiert) – bei einer Reservierung wandert damit der belegte Zeitraum.
 */
function alignPeriod(trip: TripDto) {
  if (trip.status !== 'IDEA' && trip.status !== 'RESERVED') return;
  const options = periodOptions(trip);
  if (trip.startDate && trip.endDate) {
    const match = options.find((p) => p.startDate === trip.startDate && p.endDate === trip.endDate);
    if (match) {
      prefer(trip, match, true);
    } else {
      const preferred = options.find((p) => p.preferred);
      if (preferred) {
        preferred.startDate = trip.startDate;
        preferred.endDate = trip.endDate;
      } else {
        options.push({ id: `po${++seq}`, startDate: trip.startDate, endDate: trip.endDate, preferred: true });
      }
    }
  } else {
    for (const p of options) p.preferred = false;
  }
}

// --- Feiertage (#17): Bundesweit + die wichtigsten Landesfeiertage, wie Jollyday sie liefert ---
const SUBDIVISIONS = ['bw', 'by', 'be', 'bb', 'hb', 'hh', 'he', 'mv', 'ni', 'nw', 'rp', 'sl', 'sn', 'st', 'sh', 'th'];

function iso(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
/** Ostersonntag nach der Gaußschen Osterformel (gregorianischer Kalender). */
function easter(year: number): Date {
  const a = year % 19, b = Math.floor(year / 100), c = year % 100;
  const d = Math.floor(b / 4), e = b % 4, f = Math.floor((b + 8) / 25), g = Math.floor((b - f + 1) / 3);
  const h = (19 * a + b - d - g + 15) % 30, i = Math.floor(c / 4), k = c % 4;
  const l = (32 + 2 * e + 2 * i - h - k) % 7, m = Math.floor((a + 11 * h + 22 * l) / 451);
  const month = Math.floor((h + l - 7 * m + 114) / 31), day = ((h + l - 7 * m + 114) % 31) + 1;
  return new Date(year, month - 1, day);
}
function offset(base: Date, days: number): Date {
  const d = new Date(base);
  d.setDate(d.getDate() + days);
  return d;
}
function germanHolidays(year: number, sub: string): HolidayDto[] {
  const e = easter(year);
  const has = (...states: string[]) => states.includes(sub);
  const list: [Date, string][] = [
    [new Date(year, 0, 1), 'Neujahr'],
    [offset(e, -2), 'Karfreitag'],
    [offset(e, 1), 'Ostermontag'],
    [new Date(year, 4, 1), 'Tag der Arbeit'],
    [offset(e, 39), 'Christi Himmelfahrt'],
    [offset(e, 50), 'Pfingstmontag'],
    [new Date(year, 9, 3), 'Tag der Deutschen Einheit'],
    [new Date(year, 11, 25), 'Erster Weihnachtstag'],
    [new Date(year, 11, 26), 'Zweiter Weihnachtstag'],
  ];
  if (has('bw', 'by', 'st')) list.push([new Date(year, 0, 6), 'Heilige Drei Könige']);
  if (has('be') && year >= 2019) list.push([new Date(year, 2, 8), 'Internationaler Frauentag']);
  if (has('bw', 'by', 'he', 'nw', 'rp', 'sl')) list.push([offset(e, 60), 'Fronleichnam']);
  if (has('th') && year >= 2019) list.push([new Date(year, 8, 20), 'Weltkindertag']);
  if (has('bb', 'mv', 'sn', 'st', 'th')) list.push([new Date(year, 9, 31), 'Reformationstag']);
  if (has('bw', 'by', 'nw', 'rp', 'sl')) list.push([new Date(year, 10, 1), 'Allerheiligen']);
  if (sub === 'sn' && year >= 1990) {
    // Buß- und Bettag: Mittwoch vor dem Totensonntag (Sonntag vor dem 23.11.)
    const totensonntag = new Date(year, 10, 23);
    const sonntag = new Date(year, 10, 23 - totensonntag.getDay());
    list.push([new Date(sonntag.getFullYear(), sonntag.getMonth(), sonntag.getDate() - 4), 'Buß- und Bettag']);
  }
  return list
    .map(([date, name]) => ({ date: iso(date), name }))
    .sort((a, b) => a.date.localeCompare(b.date));
}
function mockHolidays(path: string): HolidayDto[] {
  const q = new URL(path, 'http://mock').searchParams;
  const from = q.get('from') ?? '', to = q.get('to') ?? '';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) fail('Von- und Bis-Datum werden benötigt.');
  if (to < from) fail('Das Bis-Datum darf nicht vor dem Von-Datum liegen.');
  if (new Date(to).getTime() - new Date(from).getTime() > 400 * 864e5) fail('Zeiträume von mehr als 400 Tagen werden nicht unterstützt.');
  const raw = (q.get('subdivision') ?? '').trim().toLowerCase();
  const sub = raw === '' || raw === 'de' ? '' : raw;
  if (sub && !SUBDIVISIONS.includes(sub)) fail(`Unbekanntes Bundesland (z. B. nw, by, he) – gefunden: ${q.get('subdivision')}`);
  const out: HolidayDto[] = [];
  for (let y = Number(from.slice(0, 4)); y <= Number(to.slice(0, 4)); y++) {
    out.push(...germanHolidays(y, sub).filter((h) => h.date >= from && h.date <= to));
  }
  return out;
}

const MAX_OPTIONS = 50;
type OptionSeed = Partial<Omit<AccommodationOptionDto, 'id' | 'tripId' | 'name' | 'pricePerNight' | 'priceTotal'
  | 'pricePerNightInTripCurrency' | 'priceTotalInTripCurrency'>>;

function seedOption(id: string, tripId: string, name: string, over: OptionSeed): AccommodationOptionDto {
  return withPrices({
    id, tripId, name, placeName: null, latitude: null, longitude: null, link: null, amount: null, priceUnit: null,
    nights: null, currency: null, exchangeRate: null, tripCurrency: 'EUR', freeCancellationUntil: null,
    cancellationTerms: null, board: 'NONE', notes: null, stay: { ...STAY_NONE }, position: 0,
    status: 'WATCHING', createdAt: '2026-11-20T10:00:00.000Z',
    // mit Preis gilt ohne Angabe die Reiserwährung (Kurs 1), wie das Backend antwortet
    ...(over.amount != null ? { priceUnit: 'TOTAL', currency: 'EUR', exchangeRate: 1 } : {}),
    ...over,
  });
}

/**
 * Details aus der Eingabe, mit denselben Prüfungen und Meldungen wie das Backend (AccommodationService,
 * OptionPrice, StayDetails). `current` ist die gespeicherte Option – nur für „gebucht“ braucht der
 * Zeitraum Check-in/Check-out im Reisezeitraum ohne Überschneidung.
 */
function optionDetails(
  trip: TripDto,
  body: AccommodationOptionInput,
  list: AccommodationOptionDto[],
  current: { id: string; status: OptionStatus } | null,
) {
  const name = String(body.name ?? '').trim();
  if (!name) fail('Der Name der Unterkunft fehlt.');
  const nights = body.nights ?? null;
  if (nights != null && (!Number.isInteger(nights) || nights < 1 || nights > 365)) {
    fail('Die Anzahl der Nächte muss zwischen 1 und 365 liegen.');
  }
  if (body.amount != null && body.amount <= 0) fail('Der Preis muss größer als 0 sein.');
  if (body.link && !/^https?:\/\/\S+$/i.test(body.link)) fail('Der Link muss mit http:// oder https:// beginnen.');
  // Ohne Preis bleiben Währung, Kurs und Einheit leer – wie in der Antwort des Backends
  const price = body.amount == null ? null : checkedPrice(body, trip.currency);
  const stay = checkedStay(body.stay, {
    trip, bookedOthers: list.filter((o) => o.id !== current?.id && o.status === 'BOOKED'),
    booked: current?.status === 'BOOKED',
  });
  return {
    name, placeName: body.placeName ?? null, latitude: body.latitude ?? null, longitude: body.longitude ?? null,
    link: body.link ?? null, amount: body.amount ?? null, priceUnit: price ? (body.priceUnit ?? 'TOTAL') : null, nights,
    currency: price?.currency ?? null, exchangeRate: price?.exchangeRate ?? null,
    freeCancellationUntil: body.freeCancellationUntil ?? null, cancellationTerms: body.cancellationTerms ?? null,
    board: body.board ?? 'NONE', notes: body.notes ?? null, stay: stay ?? { ...STAY_NONE },
  };
}

export async function mockRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  await new Promise((r) => setTimeout(r, 60));
  const method = (init.method ?? 'GET').toUpperCase();
  const body = init.body ? JSON.parse(String(init.body)) : {};
  let m: RegExpMatchArray | null;
  // Wie über HTTP: Aufrufer bekommen Kopien, keine gemeinsamen Objekte (sonst sieht Vue Änderungen nicht).
  const ok = (v: unknown) => (v === undefined ? undefined : structuredClone(v)) as T;

  if (path === '/api/v1/me') {
    return ok({ userId: ME, displayName: NAMES[ME], email: 'anna@example.com' } satisfies MeDto);
  }
  if (path === '/api/v1/trips' && method === 'GET') return ok(trips);
  if (path === '/api/v1/trips' && method === 'POST') {
    const trip: TripDto = { id: `t${++seq}`, status: 'IDEA', currency: 'EUR', organizerId: ME, paymentTerms: {}, periods: [], ...body };
    // Mit Zeitraum angelegt: der ist der bevorzugte mögliche Zeitraum (#17)
    if (trip.startDate && trip.endDate) {
      trip.periods = [{ id: `po${++seq}`, startDate: trip.startDate, endDate: trip.endDate, preferred: true }];
    }
    trips.unshift(trip);
    participants[trip.id] = [{ tripId: trip.id, userId: ME, role: 'OWNER', displayName: NAMES[ME] }];
    expenses[trip.id] = []; packing[trip.id] = [];
    return ok(trip);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (method === 'GET') return ok(trip);
    if (method === 'PUT') {
      // PUT ersetzt die Stammdaten; fehlende Felder heißen „nicht gesetzt“ (wie über HTTP)
      const rest = body as Record<string, unknown>;
      for (const key of ['title', 'paymentTerms', 'version']) {
        if (rest[key] !== undefined) Object.assign(trip, { [key]: rest[key] });
      }
      for (const key of ['startDate', 'endDate', 'destination']) {
        Object.assign(trip, { [key]: (rest[key] as string | undefined) ?? undefined });
      }
      for (const key of ['latitude', 'longitude']) {
        Object.assign(trip, { [key]: (rest[key] as number | null | undefined) ?? null });
      }
      if (trip.status === 'RESERVED' && !(trip.startDate && trip.endDate)) {
        fail('Ab dem Status RESERVED braucht die Reise einen Zeitraum (Start und Ende).');
      }
      alignPeriod(trip);
      return ok(trip);
    }
    // mit der Reise entfallen auch ihre Unterkunfts-Optionen (#19)
    if (method === 'DELETE') { trips.splice(trips.indexOf(trip), 1); delete accommodation[trip.id]; return ok(undefined); }
  }
  // Statusmodell (#15): gleiche Regeln wie das Backend
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/status$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const status = body.status as TripStatus;
    const periodId = body.periodId as string | undefined;
    if (periodId !== undefined) {
      // Reservieren für einen der gesammelten Zeiträume (#18): nur dort, nur eigene Zeiträume
      if (status !== 'RESERVED') fail('Ein Zeitraum lässt sich nur beim Reservieren mitgeben.');
      requireEditablePeriods(trip);
      const option = periodOptions(trip).find((p) => p.id === periodId)
        ?? fail('Möglicher Zeitraum nicht gefunden.');
      prefer(trip, option, true);
    }
    if (!nextStatuses(trip.status).includes(status)) {
      fail(`Wechsel von ${trip.status} zu ${status} ist nicht erlaubt.`);
    }
    if (status === 'RESERVED' && !(trip.startDate && trip.endDate)) {
      fail('Reservieren geht erst mit einem Zeitraum (Start und Ende).');
    }
    if (status === 'PLANNED' && !(trip.startDate && trip.endDate)) {
      fail('Festlegen geht erst mit einem festen Zeitraum (Start und Ende).');
    }
    // Gebuchte Unterkunfts-Optionen sind die Unterkünfte der Reise (#19)
    if (status === 'BOOKED' && !(accommodation[trip.id] ?? []).some((o) => o.status === 'BOOKED')) {
      fail('Buchen geht erst mit mindestens einer Unterkunft oder Strecke.');
    }
    trip.status = status;
    if (status === 'PLANNED') trip.periods = []; // festgelegt: die Möglichkeiten entfallen
    if (status === 'IDEA' || status === 'RESERVED') {
      // Reservierung aufheben: der Zeitraum der Reise wird wieder der bevorzugte, ohne Datenverlust.
      // Rückkehr von „festgelegt“ zu „reserviert“: genauso.
      const options = periodOptions(trip);
      const match = trip.startDate && trip.endDate
        ? options.find((p) => p.startDate === trip.startDate && p.endDate === trip.endDate)
        : undefined;
      if (match) {
        prefer(trip, match, true);
      } else if (trip.startDate && trip.endDate) {
        options.push({ id: `po${++seq}`, startDate: trip.startDate, endDate: trip.endDate, preferred: true });
        prefer(trip, options[options.length - 1], true);
      }
    }
    return ok(trip);
  }
  // Mögliche Zeiträume (#17): gleiche Regeln wie das Backend
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/periods(?:\/([^/]+))?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    requireEditablePeriods(trip);
    const options = periodOptions(trip);
    if (!m[2] && method === 'POST') {
      const { startDate, endDate } = body as { startDate: string; endDate: string; preferred: boolean };
      if (!startDate || !endDate) fail('Start- und Enddatum werden benötigt.');
      if (endDate < startDate) fail('Das Enddatum darf nicht vor dem Startdatum liegen.');
      if (options.some((p) => p.startDate === startDate && p.endDate === endDate)) {
        fail('Dieser Zeitraum ist schon als Möglichkeit gespeichert.');
      }
      if (options.length >= MAX_PERIODS) {
        const oldest = options.find((p) => !p.preferred);
        if (!oldest) fail(`Bitte zuerst einen möglichen Zeitraum entfernen – mehr als ${MAX_PERIODS} passen nicht.`);
        options.splice(options.indexOf(oldest), 1);
      }
      const option: TripPeriodDto = { id: `po${++seq}`, startDate, endDate, preferred: false };
      options.push(option);
      prefer(trip, option, body.preferred === true);
      return ok(trip);
    }
    const option = options.find((p) => p.id === m![2]) ?? fail('Möglicher Zeitraum nicht gefunden.');
    if (method === 'PUT') {
      prefer(trip, option, body.preferred === true);
      return ok(trip);
    }
    if (method === 'DELETE') {
      if (trip.status === 'RESERVED' && option.preferred) {
        fail('Der reservierte Zeitraum lässt sich nicht entfernen – reserviere zuerst einen anderen.');
      }
      options.splice(options.indexOf(option), 1);
      syncPeriodFromPreferred(trip);
      return ok(undefined);
    }
  }
  if (path.startsWith('/api/v1/holidays')) return ok(mockHolidays(path));
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/participants(?:\/([^/]+))?$/))) {
    const list = participants[m[1]] ?? [];
    if (method === 'GET') return ok(list);
    const p = list.find((x) => x.userId === m![2]);
    if (method === 'PUT' && p) { p.role = body.role as Role; return ok(p); }
    if (method === 'DELETE' && p) { list.splice(list.indexOf(p), 1); return ok(undefined); }
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/invitations$/))) {
    return ok({ token: 'demo-token-abc123', role: body.role, expiresAt: new Date(Date.now() + 7 * 864e5).toISOString() } satisfies InvitationDto);
  }
  if (path.startsWith('/api/v1/invitations/')) return ok({ tripId: 't1' });
  if (method === 'DELETE' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses\/([^/]+)$/))) {
    const list = expenses[m[1]] ?? [];
    const i = list.findIndex((x) => x.id === m![2]);
    if (i < 0) fail('Ausgabe nicht gefunden.');
    list.splice(i, 1);
    return ok(undefined);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses(\/balances|\/settlements)?$/))) {
    if (m[2] === '/balances') return ok(balances(m[1]));
    if (m[2] === '/settlements') return ok(settlements(m[1]));
    if (method === 'POST') {
      const e: ExpenseDto = {
        id: `e${++seq}`, payerId: body.payerId ?? ME, amount: body.amount, description: body.description,
        date: plusDays(0), participants: body.participants,
      };
      (expenses[m[1]] ??= []).unshift(e);
      return ok(e);
    }
    return ok(expenses[m[1]] ?? []);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/packing(?:\/([^/]+)(\/toggle)?)?$/))) {
    const list = (packing[m[1]] ??= []);
    if (method === 'POST' && !m[2]) { const it = { id: `p${++seq}`, text: body.text, checked: false }; list.push(it); return ok(it); }
    const it = list.find((x) => x.id === m![2]);
    if (it && m[3]) { it.checked = !it.checked; return ok(it); }
    if (it && method === 'DELETE') { list.splice(list.indexOf(it), 1); return ok(undefined); }
    return ok(list);
  }
  // Unterkunfts-Optionen (#19): alle Teilnehmer lesen, OWNER und EDITOR ändern
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/accommodation-options(?:\/([^/]+)(\/status)?)?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const list = (accommodation[trip.id] ??= []);
    if (method === 'POST' && !m[2]) {
      if (list.length >= MAX_OPTIONS) fail(`Mehr als ${MAX_OPTIONS} Unterkunfts-Optionen passen nicht an eine Reise – verwirf zuerst eine.`);
      const created: Omit<AccommodationOptionDto, keyof ComputedPrices> = {
        ...optionDetails(trip, body as AccommodationOptionInput, list, null), id: `a${++seq}`, tripId: trip.id,
        tripCurrency: trip.currency, status: 'WATCHING', createdAt: new Date().toISOString(),
        position: list.reduce((max, o) => Math.max(max, o.position), 0) + 1, // wie im Backend: ans Ende
      };
      list.push(withPrices(created));
      return ok(list[list.length - 1]);
    }
    if (method === 'GET' && !m[2]) return ok(byPosition(list)); // gespeicherte Reihenfolge, wie das Backend
    if (method === 'PUT' && m[2] === 'order') {
      // Gespeicherte Reihenfolge (#20): genau die Optionen der Reise, jede genau einmal
      const ids = body.optionIds as string[];
      const known = new Set(list.map((o) => o.id));
      if (!Array.isArray(ids) || ids.length !== list.length || new Set(ids).size !== ids.length
        || ids.some((id) => !known.has(id))) {
        fail('Die Reihenfolge muss genau die Unterkünfte der Reise enthalten – die Ansicht ist veraltet, bitte neu laden.');
      }
      ids.forEach((id, i) => { list.find((o) => o.id === id)!.position = i + 1; });
      return ok(undefined);
    }
    const option = list.find((x) => x.id === m![2]) ?? fail('Unterkunfts-Option nicht gefunden.');
    if (method === 'POST' && m[3]) {
      const target = body.status as OptionStatus;
      // Jeder Wechsel ist erlaubt, auch zurück von „gebucht“ – nur „gebucht“ braucht einen passenden Zeitraum
      if (target === 'BOOKED') {
        checkedStay(option.stay, {
          trip, bookedOthers: list.filter((o) => o !== option && o.status === 'BOOKED'), booked: true,
        });
      }
      option.status = target;
      return ok(option);
    }
    if (method === 'PUT') {
      Object.assign(option, optionDetails(trip, body as AccommodationOptionInput, list, option)); // Status, Position und Anlegezeit bleiben
      Object.assign(option, withPrices(option));
      return ok(option);
    }
    if (method === 'DELETE') {
      if (option.status === 'BOOKED') {
        fail('Diese Unterkunft ist gebucht und gehört damit zur Reise – zum Löschen zuerst den Status ändern (z. B. „verworfen“ nach einer Stornierung).');
      }
      list.splice(list.indexOf(option), 1);
      return ok(undefined);
    }
    return ok(option);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/savings-plan$/))) {
    if (method === 'POST') {
      const target = Number(body.targetAmount);
      savings[m[1]] = {
        id: `s${++seq}`, tripId: m[1], userId: ME, targetAmount: target, deadline: body.deadline, monthlyRate: Math.round(target / 6),
        currency: 'EUR', savedAmount: 0, remaining: target, progress: 0, goalReached: false,
      };
    }
    return ok(savings[m[1]]);
  }
  if ((m = path.match(/^\/api\/v1\/savings-plans\/([^/]+)\/records$/))) {
    const plan = Object.values(savings).find((s) => s.id === m![1]) ?? fail('Plan nicht gefunden.');
    plan.savedAmount += Number(body.amount);
    plan.remaining = Math.max(0, plan.targetAmount - plan.savedAmount);
    plan.progress = Math.min(1, plan.savedAmount / plan.targetAmount);
    plan.goalReached = plan.savedAmount >= plan.targetAmount;
    return ok(plan);
  }
  return fail(`Mock: ${method} ${path} nicht implementiert`);
}
