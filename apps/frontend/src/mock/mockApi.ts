// Mock-Backend im Browser (VITE_AUTH_MODE=mock): Beispieldaten für Entwicklung und Screenshots.
// Trip „t1": ich bin Owner · Trip „t2": ich bin nur Betrachter.
import { shiftLocal } from '../lib/transfers';
import type {
  AccommodationOptionDto, AccommodationOptionInput, ActivityDto, ActivityInput, AirportDto, DirectRidesDto, DrivingRouteDto, TransferOptionDto, FlightStatusDto, BalanceDto, ExpenseDto,
  HolidayDto, InvitationDto, MeDto, OptionStatus, PackingItemDto, PackingShareLinkDto, ParticipantDto, Role, RouteCostDto, RouteDto, RouteInput,
  MenuInfoDto, RestaurantDto, RestaurantItemDto, SightDto, SightItemDto, RoutePlaceDto, RoutePlaceInput, SavingsPlanDto, SettlementDto, StayDetailsDto, TravelMode, TripDto,
  TripPeriodDto, TripStatus,
  BudgetDto, CostItemInput,
  ClimateDto, DailyForecastDto, ForecastDayDto,
  DeadlineDto, DeadlineOverviewDto, DeadlinesDto,
  NotificationSettingsDto, PushSubscriptionDto,
} from '../api/client';
import { todayIso } from '../lib/format';
import { byPosition, checkedPrice, checkedStay, withPrices, type ComputedPrices } from '../lib/accommodation';
import { instant, isOnDay, wallDate } from '../lib/routes';
import { nextStatuses } from '../lib/tripStatus';
import { distanceM } from '../lib/tripMap';
import { MAX_COST_ITEMS, MIGRATED_TITLE, summarize, withTotals, type CostItemBase } from '../lib/budget';
import { costSplitOf, MAX_WEIGHT } from '../lib/costSplit';
import { addLeaveEntry, leaveEntriesOfYear, leaveOverview, leaveSettings, recommendLeave, removeLeaveEntry, tripLeaveCost } from './mockLeave';
import {
  addItem as addTemplateItem, attachTemplate, createTemplate, deleteTemplate, deriveTemplate, packingTemplateDefaults,
  packingTemplates, packingWithDefaults, removeItem as removeTemplateItem, renameItem as renameTemplateItem, renameTemplate,
  reorder as reorderTemplateItems, saveDefaults as saveTemplateDefaults, templateById,
} from './mockPackingTemplates';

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
  },
  {
    id: 't2', title: 'Wochenende in Wien', destination: 'Wien, Österreich', latitude: 48.2085, longitude: 16.3721, startDate: plusDays(12), endDate: plusDays(14),
    status: 'IDEA', currency: 'EUR', organizerId: 'u-ben',
    periods: [{ id: 'po1', startDate: plusDays(12), endDate: plusDays(14), preferred: true }],
  },
  {
    // Idee mit mehreren möglichen Zeiträumen (#17): der bevorzugte ist der Zeitraum der Reise
    id: 't3', title: 'Norwegen im Sommer', destination: 'Bergen, Norwegen', latitude: 60.392, longitude: 5.322, startDate: plusDays(96), endDate: plusDays(108),
    status: 'IDEA', currency: 'EUR', organizerId: ME,
    periods: [
      { id: 'po2', startDate: plusDays(96), endDate: plusDays(108), preferred: true },
      { id: 'po3', startDate: plusDays(124), endDate: plusDays(133), preferred: false },
      { id: 'po4', startDate: plusDays(160), endDate: plusDays(169), preferred: false },
    ],
  },
  // Vergangene und gebuchte Reisen für die Weltkarte; Spanien, Frankreich und Italien grenzen aneinander
  ...([
    ['t4', 'Madrid und Toledo', 'Madrid, Spanien', 40.4168, -3.7038, -400, -393, 'ARCHIVED'],
    ['t5', 'Paris zu zweit', 'Paris, Frankreich', 48.8566, 2.3522, -250, -246, 'ARCHIVED'],
    ['t6', 'Toskana', 'Florenz, Italien', 43.7696, 11.2558, -150, -140, 'ARCHIVED'],
    ['t7', 'Zagreb und Plitvice', 'Zagreb, Kroatien', 45.815, 15.9819, -520, -512, 'ARCHIVED'],
    ['t8', 'New York', 'New York, USA', 40.7306, -73.9352, -700, -694, 'ARCHIVED'],
    ['t9', 'Japan im Frühling', 'Tokio, Japan', 35.6762, 139.6503, 200, 214, 'BOOKED'],
    ['t10', 'Island rund', 'Reykjavík, Island', 64.1466, -21.9426, 150, 158, 'PLANNED'],
  ] as const).map(([id, title, destination, latitude, longitude, from, to, status]): TripDto => ({
    id, title, destination, latitude, longitude, startDate: plusDays(from), endDate: plusDays(to),
    status, currency: 'EUR', organizerId: ME, periods: [],
  })),
];
// Aktive Einladungslinks je Reise (#79); t1 hat einen offenen Link, damit Liste und Widerruf zu sehen sind
const invitations: Record<string, InvitationDto[]> = {
  t1: [{ token: 'demo-token-anke', role: 'EDITOR', expiresAt: new Date(Date.now() + 5 * 864e5).toISOString() }],
};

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
const packingShareLinks: Record<string, PackingShareLinkDto[]> = {};
const packing: Record<string, PackingItemDto[]> = {
  t1: [
    { id: 'p1', text: 'Reisepass', checked: true, position: 0 },
    { id: 'p2', text: 'Sonnencreme', checked: true, position: 1 },
    { id: 'p3', text: 'Badesachen', checked: false, position: 2 },
    { id: 'p4', text: 'Ladekabel', checked: false, position: 3 },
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
// Strecken (#21): t1 Portugal (An- und Abreise als Flug, Mietwagen, Ausflug), t3 Norwegen (Krone mit erfasstem Kurs),
// t2 ohne. Kleiner Auszug des Flughafen-Verzeichnisses des Backends (OurAirports).
const MAX_ROUTES = 100;
const AIRPORTS: Record<string, Omit<AirportDto, 'iata'>> = {
  FAO: { name: 'Faro - Gago Coutinho International Airport', city: 'Faro', country: 'PT', latitude: 37.015909, longitude: -7.970939 },
  FRA: { name: 'Frankfurt Main Airport', city: 'Frankfurt am Main', country: 'DE', latitude: 50.026706, longitude: 8.55835 },
  HAM: { name: 'Hamburg Helmut Schmidt Airport', city: 'Hamburg', country: 'DE', latitude: 53.630402, longitude: 9.98823 },
  LIS: { name: 'Lisbon Humberto Delgado Airport', city: 'Lisbon', country: 'PT', latitude: 38.7813, longitude: -9.13592 },
  OSL: { name: 'Oslo-Gardermoen International Airport', city: 'Oslo (Gardermoen)', country: 'NO', latitude: 60.193901, longitude: 11.1004 },
  VIE: { name: 'Vienna International Airport', city: 'Vienna', country: 'AT', latitude: 48.110298, longitude: 16.5697 },
};
function airportPlace(iata: string): RoutePlaceDto {
  const a = AIRPORTS[iata];
  return { code: iata, name: a.name, city: a.city, latitude: a.latitude, longitude: a.longitude, resolved: true };
}
function namedPlace(name: string, city: string | null = null, latitude: number | null = null, longitude: number | null = null): RoutePlaceDto {
  return { code: null, name, city, latitude, longitude, resolved: false };
}
type RouteSeed = Partial<Pick<RouteDto, 'number' | 'bookingReference' | 'seat' | 'luggage' | 'cost' | 'link' | 'notes'>>;
/** Strecke wie das Backend antwortet: Kalendertage je Ortszeit am Ort, Kosten in Reiserwährung umgerechnet. */
function seedRoute(id: string, mode: TravelMode, from: RoutePlaceDto, to: RoutePlaceDto,
  departureAt: string, arrivalAt: string, over: RouteSeed = {}): RouteDto {
  const { cost: seedCost, ...rest } = over;
  const cost: RouteCostDto | null = seedCost
    ? { ...seedCost, amountInTripCurrency: Math.round(seedCost.amount * seedCost.exchangeRate * 100) / 100 }
    : null;
  return {
    id, mode, from, to, departureAt, arrivalAt,
    departureDay: wallDate(departureAt), arrivalDay: wallDate(arrivalAt),
    number: null, bookingReference: null, seat: null, luggage: null, cost, link: null, notes: null, carKind: null,
    createdAt: '2026-11-20T10:00:00.000Z', ...rest,
  };
}
const routes: Record<string, RouteDto[]> = {
  t1: [
    seedRoute('r1', 'FLIGHT', airportPlace('HAM'), airportPlace('LIS'), `${plusDays(64)}T09:30:00+02:00`, `${plusDays(64)}T12:05:00+01:00`, {
      number: 'TP 573', bookingReference: 'X7KQ2P', seat: '12A', luggage: '1 Koffer, 1 Handgepäck',
      cost: { amount: 189.99, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 189.99 },
      link: 'https://example.test/booking-tp573', notes: 'Online-Check-in ab 24 h vorher',
    }),
    seedRoute('r2', 'CAR', namedPlace('Flughafen Lissabon', 'Lisbon', 38.7742, -9.1342), namedPlace('Ferragudo', 'Algarve', 37.1236, -8.5196),
      `${plusDays(64)}T13:00:00+01:00`, `${plusDays(64)}T14:45:00+01:00`,
      { bookingReference: 'EU12345678', luggage: '2 Koffer', notes: 'Mietwagen, Vollkasko – Übergabe am Schalter 4' }),
    seedRoute('r3', 'TRAIN', namedPlace('Ferragudo, Barqueira', 'Algarve'), namedPlace('Lissabon Oriente', 'Lisbon'),
      `${plusDays(71)}T08:10:00+01:00`, `${plusDays(71)}T10:40:00+01:00`,
      { number: 'IC 5702', cost: { amount: 19.5, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 19.5 }, notes: 'Ausflug – Tickets am Automaten' }),
    seedRoute('r4', 'CAR', namedPlace('Ferragudo', 'Algarve', 37.1236, -8.5196), namedPlace('Flughafen Faro', 'Faro', 37.0144, -7.9659),
      `${plusDays(78)}T08:00:00+01:00`, `${plusDays(78)}T09:00:00+01:00`, { notes: 'Mietwagen zurückgeben, 30 Minuten einplanen' }),
    seedRoute('r5', 'FLIGHT', airportPlace('FAO'), airportPlace('HAM'), `${plusDays(78)}T11:20:00+01:00`, `${plusDays(78)}T15:35:00+02:00`, {
      number: 'X3 2812', seat: '14F', luggage: '1 Koffer', cost: { amount: 129, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 129 },
    }),
  ],
  t3: [
    seedRoute('r6', 'FLIGHT', airportPlace('FRA'), airportPlace('OSL'), `${plusDays(96)}T10:15:00+02:00`, `${plusDays(96)}T12:35:00+02:00`, {
      number: 'LH 860', bookingReference: 'Z8TQ4M', seat: '21C', luggage: '1 Koffer',
      cost: { amount: 1290, currency: 'NOK', exchangeRate: 0.085, amountInTripCurrency: 109.65 },
      link: 'https://example.test/booking-lh860', notes: 'Gepäck direkt nach Bergen durchgecheckt',
    }),
    seedRoute('r7', 'FLIGHT', airportPlace('OSL'), airportPlace('FRA'), `${plusDays(108)}T16:50:00+02:00`, `${plusDays(108)}T19:25:00+02:00`, {
      number: 'LH 861', seat: '21C', cost: { amount: 1290, currency: 'NOK', exchangeRate: 0.085, amountInTripCurrency: 109.65 },
    }),
  ],
  // t2: dort ist die angemeldete Person nur VIEWER – die Strecken ihres Partners lassen sich nur ansehen.
  t2: [
    seedRoute('r8', 'FLIGHT', airportPlace('HAM'), airportPlace('VIE'), `${plusDays(12)}T08:20:00+01:00`, `${plusDays(12)}T11:35:00+01:00`, {
      number: 'OS 172', bookingReference: 'K4MP9T', seat: '09F',
      cost: { amount: 129, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 129 }, notes: 'Handgepäck only – online eingecheckt von Ben',
    }),
    seedRoute('r9', 'FLIGHT', airportPlace('VIE'), airportPlace('HAM'), `${plusDays(14)}T18:10:00+01:00`, `${plusDays(14)}T20:25:00+01:00`, {
      number: 'OS 173', seat: '09F', cost: { amount: 129, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 129 },
    }),
  ],
};

type RouteDetails = Omit<RouteDto, 'id' | 'tripId' | 'createdAt'>;
/** Details aus der Eingabe, mit denselben Prüfungen und Meldungen wie das Backend (Route, RouteCost, ItineraryService). */
function routeDetails(trip: TripDto, body: RouteInput): RouteDetails {
  const mode = body.mode as TravelMode;
  if (!mode) fail('Die Verkehrsart der Strecke fehlt.');
  const flight = mode === 'FLIGHT';
  const place = (p: RoutePlaceInput | undefined, missing: string): RoutePlaceDto => {
    if (!p) fail(missing);
    const code = (p.code ?? '').trim().toUpperCase() || null;
    if (code && !/^[A-Z]{3}$/.test(code)) fail('Ein Flughafencode hat 3 Buchstaben, z. B. HAM.');
    const known = flight && code ? AIRPORTS[code] : undefined;
    if (known && code) return { code, name: known.name, city: known.city, latitude: known.latitude, longitude: known.longitude, resolved: true };
    if (flight && !code) fail('Bei einem Flug brauchen Abflug und Ankunft einen Flughafencode (3 Buchstaben), z. B. HAM.');
    // Ohne Verzeichniseintrag: Name frei erfassen; steht keiner da, gilt der Code als Name
    const name = (p.name ?? '').trim() || code || '';
    if (!name) fail('Start und Ziel brauchen einen Namen – Adresse, Bahnhof oder Hafen.');
    return { code, name, city: (p.city ?? '').trim() || null, latitude: p.latitude ?? null, longitude: p.longitude ?? null, resolved: false };
  };
  const from = place(body.from, 'Der Start der Strecke fehlt.');
  const to = place(body.to, 'Das Ziel der Strecke fehlt.');
  if (flight && from.code === to.code) fail('Abflug und Ankunft sind derselbe Flughafen – bitte das Ziel prüfen.');
  if (!body.departureAt || !body.arrivalAt) fail('Abfahrt und Ankunft gehören zur Strecke – trag beide Zeiten ein.');
  if (instant(body.arrivalAt) < instant(body.departureAt)) fail('Die Ankunft liegt vor der Abfahrt – bitte die Zeiten prüfen.');
  if (body.link && !/^https?:\/\/\S+$/i.test(body.link)) fail('Der Link muss mit http:// oder https:// beginnen.');
  let cost: RouteCostDto | null = null;
  if (body.amount != null) {
    if (body.amount <= 0) fail('Die Kosten müssen größer als 0 sein.');
    const currency = (body.currency ?? '').trim().toUpperCase() || trip.currency;
    if (!/^[A-Z]{3}$/.test(currency)) fail('Währung als ISO-4217-Code angeben, z. B. EUR.');
    let rate = body.exchangeRate ?? null;
    if (currency === trip.currency) {
      if (rate != null && rate !== 1) fail('Kosten in Reiserwährung haben den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
      rate = 1;
    } else {
      if (rate == null) fail(`Für Kosten in ${currency} fehlt der Kurs: 1 ${currency} = ? ${trip.currency}.`);
      if (rate <= 0) fail('Der Kurs muss größer als 0 sein.');
    }
    cost = { amount: body.amount, currency, exchangeRate: rate, amountInTripCurrency: Math.round(body.amount * rate * 100) / 100 };
  }
  const text = (v?: string | null) => (v?.trim() ? v.trim() : null);
  return {
    mode, from, to, departureAt: body.departureAt, arrivalAt: body.arrivalAt,
    departureDay: wallDate(body.departureAt), arrivalDay: wallDate(body.arrivalAt),
    number: text(body.number), bookingReference: text(body.bookingReference), seat: text(body.seat), luggage: text(body.luggage),
    cost, link: text(body.link), notes: text(body.notes),
    carKind: mode === 'CAR' && body.carKind ? body.carKind : null,
  };
}

const savings: Record<string, SavingsPlanDto> = {
  t1: {
    id: 's1', tripId: 't1', userId: ME, targetAmount: 1500, deadline: plusDays(50), monthlyRate: 375,
    currency: 'EUR', savedAmount: 600, remaining: 900, progress: 0.4, goalReached: false,
  },
};
let seq = 100;

// Kosten je Buchung (#26): die frühere Zahlungsbedingung von t1 ist als Veranstalter-Position migriert
const costItems: Record<string, CostItemBase[]> = {
  t1: [
    {
      id: 'c1', tripId: 't1', position: 0, category: 'OTHER', title: MIGRATED_TITLE, referenceType: null, referenceId: null,
      estimate: 1500, actual: null, currency: 'EUR', exchangeRate: 1, bookedBy: null,
      splitMode: 'EQUAL', shares: [],
      payments: [
        { id: 'z1', date: plusDays(20), amount: 300, paidOn: null, paidBy: null },
        { id: 'z2', date: plusDays(50), amount: 1200, paidOn: null, paidBy: null },
      ],
    },
    {
      id: 'c2', tripId: 't1', position: 1, category: 'TRANSPORT', title: 'Flüge Porto', referenceType: null, referenceId: null,
      estimate: 480, actual: 476, currency: 'EUR', exchangeRate: 1, bookedBy: 'u-ben',
      splitMode: 'EQUAL', shares: [],
      payments: [{ id: 'z3', date: plusDays(-5), amount: 476, paidOn: plusDays(-5), paidBy: 'u-ben' }],
    },
    {
      id: 'c3', tripId: 't1', position: 2, category: 'ACTIVITY', title: 'Surfkurs', referenceType: null, referenceId: null,
      estimate: 250, actual: null, currency: 'USD', exchangeRate: 0.92, bookedBy: null,
      // Anteile (#27): der Surfkurs betrifft nur Anna und Ben, im Verhältnis 2 : 1
      splitMode: 'SHARES', shares: [{ userId: ME, weight: 2 }, { userId: 'u-ben', weight: 1 }],
      payments: [
        { id: 'z4', date: plusDays(10), amount: 100, paidOn: plusDays(-2), paidBy: 'u-ben' },
        { id: 'z5', date: plusDays(35), amount: 150, paidOn: null, paidBy: null },
      ],
    },
  ],
};

// --- Fristen (#22): Die Termine kommen aus Kosten, Unterkunft und Strecken; hier stehen nur Häkchen und Abstände ---
const deadlineMarks: Record<string, Record<string, string>> = {}; // Reise → "art:referenz" → erledigt am
const reminderDays: Record<string, number[]> = {};
const DEFAULT_REMINDER: number[] = [7, 2];
// --- Web Push (#28): Geräte des Nutzers und Schalter je Reise; ein Eintrag fehlt, bis er einmal gesetzt wurde ---
const pushDevices: PushSubscriptionDto[] = [];
/** Erinnerungen an Ausflüge und Touren der eigenen Person (Mehr → Erinnerungen). */
let reminderPrefs = { enabled: true, daysBefore: 1, remindAt: '20:00' };
/** Heute abgehakte Aktivitäten je Reise (#222). */
const doneToday: Record<string, Set<string>> = {};
const pushSettings: Record<string, boolean> = {};
const roleOf = (tripId: string) => (participants[tripId] ?? []).find((p) => p.userId === ME)?.role;

/** Was die Fachmodule melden – ohne Häkchen und Stand, die setzt {@link mockDeadlines}. */
function sourceDeadlines(tripId: string): Omit<DeadlineDto, 'status'>[] {
  const out: Omit<DeadlineDto, 'status'>[] = [];
  for (const item of costItems[tripId] ?? []) {
    for (const p of item.payments ?? []) {
      out.push({
        tripId, kind: 'BUDGET_PAYMENT', referenceId: p.id, title: item.title, dueOn: p.date,
        amountInTripCurrency: Math.round(p.amount * (item.exchangeRate ?? 1) * 100) / 100,
        doneOn: p.paidOn ?? null, doneBySource: p.paidOn != null,
      });
    }
  }
  for (const o of accommodation[tripId] ?? []) {
    if (o.status !== 'BOOKED') continue; // nur Gebuchtes hat Termine
    if (o.freeCancellationUntil) {
      out.push({ tripId, kind: 'ACCOMMODATION_CANCELLATION', referenceId: o.id, title: o.name, dueOn: o.freeCancellationUntil,
        amountInTripCurrency: o.priceTotalInTripCurrency ?? null, doneOn: null, doneBySource: false });
    }
    const stay = o.stay;
    if (stay?.checkInDate) {
      out.push({ tripId, kind: 'ACCOMMODATION_CHECKIN', referenceId: o.id, title: o.name, dueOn: stay.checkInDate,
        amountInTripCurrency: null, doneOn: null, doneBySource: false });
    }
  }
  for (const r of routes[tripId] ?? []) {
    if (r.mode !== 'FLIGHT' || !r.departureDay) continue; // Boarding gibt es nur am Flughafen
    const title = r.number ? `Flug ${r.from.code} → ${r.to.code} (${r.number})` : `Flug ${r.from.code} → ${r.to.code}`;
    out.push({ tripId, kind: 'ROUTE_BOARDING', referenceId: r.id, title, dueOn: r.departureDay, amountInTripCurrency: null,
      doneOn: null, doneBySource: false });
  }
  return out;
}

function mockDeadlines(tripId: string, today: string): DeadlineDto[] {
  const marks = deadlineMarks[tripId] ?? {};
  return sourceDeadlines(tripId)
    .map((d) => {
      const doneOn = d.doneOn ?? marks[`${d.kind}:${d.referenceId}`] ?? null;
      const status: DeadlineDto['status'] = doneOn ? 'DONE' : d.dueOn < today ? 'MISSED' : 'OPEN';
      return { ...d, doneOn, status };
    })
    .sort((a, b) => a.dueOn.localeCompare(b.dueOn) || a.title.localeCompare(b.title));
}

const mockDeadlineList = (tripId: string): DeadlinesDto => {
  const today = todayIso();
  return { today, reminderDays: reminderDays[tripId] ?? DEFAULT_REMINDER, deadlines: mockDeadlines(tripId, today) };
};

/** Übersetzt den Request in eine Position; fehlende Werte ergänzt die Reise (Währung, Kurs 1). */
function costItemDetails(trip: TripDto, body: CostItemInput, id: string, position: number): CostItemBase {
  const currency = (body.currency ?? trip.currency).toUpperCase();
  return {
    id, tripId: trip.id, position, category: body.category, title: body.title,
    referenceType: body.referenceType ?? null, referenceId: body.referenceId ?? null,
    estimate: body.estimate ?? null, actual: body.actual ?? null, currency,
    exchangeRate: currency === trip.currency ? 1 : (body.exchangeRate ?? 1), bookedBy: body.bookedBy ?? null,
    ...splitOf(trip, body),
    payments: (body.payments ?? []).map((p) => ({ id: p.id ?? `z${++seq}`, date: p.date, amount: p.amount, paidOn: p.paidOn ?? null, paidBy: p.paidBy ?? null })),
  };
}

/** Verteilung (#27) wie das Backend: Anteile nur für Teilnehmer der Reise, ganze Zahlen von 1 bis 1000. */
function splitOf(trip: TripDto, body: CostItemInput): Pick<CostItemBase, 'splitMode' | 'shares'> {
  if (body.splitMode !== 'SHARES') return { splitMode: 'EQUAL', shares: [] };
  const ids = (participants[trip.id] ?? []).map((p) => p.userId);
  const seen = new Set<string>();
  const shares = (body.shares ?? []).map((s) => {
    if (!ids.includes(s.userId)) fail('Anteile müssen Teilnehmer der Reise sein.');
    if (seen.has(s.userId)) fail('Für einen Teilnehmer ist nur ein Anteil möglich.');
    if (!Number.isInteger(s.weight) || s.weight < 1 || s.weight > MAX_WEIGHT) fail('Anteile sind ganze Zahlen von 1 bis 1000.');
    seen.add(s.userId);
    return { userId: s.userId, weight: s.weight };
  });
  if (!shares.length) fail('Bei Anteilen braucht mindestens ein Teilnehmer ein Gewicht.');
  return { splitMode: 'SHARES', shares };
}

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

// Fehler wie vom Backend: „nicht gefunden“ ist ein 404 mit Titel, alles andere ein 400 (siehe GlobalExceptionHandler).
const fail: (msg: string) => never = (msg) => {
  const notFound = /nicht gefunden/.test(msg);
  throw Object.assign(new Error(msg), { status: notFound ? 404 : 400, title: notFound ? 'Nicht gefunden' : undefined });
};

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
// Restaurants (#24): sechs Speisebetriebe rund um den angefragten Punkt (Abstände in Metern, Nord/Ost-Abweichung),
// wie sie das Backend aus OpenStreetMap liefern würde – gefiltert nach Umkreis, Küche und „jetzt offen“.
const CUISINE_LABELS: Record<string, string> = {
  portuguese: 'portugiesisch', seafood: 'Meeresfrüchte', coffee_shop: 'Café', bakery: 'Backwaren', italian: 'italienisch',
  pizza: 'Pizza', japanese: 'japanisch', sushi: 'Sushi', barbecue: 'Grill', burger: 'Burger', sandwich: 'Sandwiches',
};
function mockRestaurants(path: string): RestaurantDto {
  const q = new URL(path, 'http://mock').searchParams;
  const lat = Number(q.get('lat')), lon = Number(q.get('lon'));
  const radius = Number(q.get('radius') ?? '1000');
  const cuisine = q.get('cuisine')?.trim().toLowerCase() || null;
  const openOnly = q.get('open') === 'true';
  if (!Number.isFinite(lat) || Math.abs(lat) > 90 || !Number.isFinite(lon) || Math.abs(lon) > 180) {
    fail('Koordinaten müssen zwischen -90 und 90 bzw. -180 und 180 liegen.');
  }
  if (radius < 100 || radius > 5000) fail('Der Umkreis muss zwischen 100 und 5000 Metern liegen.');
  // [Name, Art, Küchen, Öffnungszeiten, jetzt offen, Meter nach Norden, Meter nach Osten, Adresse]
  const rows: [string, RestaurantItemDto['kind'], string[], string | null, boolean | null, number, number, string | null][] = [
    ['O Sapo Gordo', 'RESTAURANT', ['portuguese', 'seafood'], 'Mo-Su 12:00-22:00', true, 60, 40, 'Rua do Porto 12'],
    ['Pastelaria Doce Mar', 'CAFE', ['coffee_shop', 'bakery'], 'Mo-Sa 07:30-19:00; Su 08:00-13:00', true, 140, -90, 'Rua do Porto 3'],
    ['Pizza al Forno', 'RESTAURANT', ['italian', 'pizza'], 'Mo-Su 11:30-23:00', false, -220, 160, null],
    ['Sushi Bar Kaito', 'RESTAURANT', ['japanese', 'sushi'], 'Tu-Su 18:00-22:30', false, 310, 260, null],
    ['Churrasqueira Rio', 'RESTAURANT', ['portuguese', 'barbecue'], null, null, -380, -300, null],
    ['Snack do Beco', 'FAST_FOOD', ['burger', 'sandwich'], 'Mo-Fr 11:00-20:00', true, 520, -440, null],
  ];
  const cos = Math.cos((lat * Math.PI) / 180);
  const all: RestaurantItemDto[] = rows.map(([name, kind, cuisines, openingHours, openNow, north, east, address], i) => {
    const distanceM = Math.round(Math.hypot(north, east));
    return {
      id: `node/${880_000 + i}`, name, kind, kindLabel: kind === 'RESTAURANT' ? 'Restaurant' : kind === 'CAFE' ? 'Café' : 'Imbiss',
      cuisines, cuisineLabel: cuisines.map((c) => CUISINE_LABELS[c] ?? c).join(', '), distanceM, openingHours, openNow,
      mapUrl: `https://www.openstreetmap.org/node/${880_000 + i}`,
      latitude: lat + north / 111_320, longitude: lon + east / (111_320 * cos), address,
    };
  }).sort((a, b) => a.distanceM - b.distanceM);
  const items = all.filter((r) => r.distanceM <= radius && (!cuisine || r.cuisines.includes(cuisine)) && (!openOnly || r.openNow === true));
  const zone = 'Europe/Lisbon';
  return {
    status: 'ready', stale: false, refreshing: false, latitude: lat, longitude: lon, radiusM: radius,
    fetchedAt: new Date(Date.now() - 5 * 60_000).toISOString(), zone,
    localTime: new Intl.DateTimeFormat('de-DE', { hour: '2-digit', minute: '2-digit', timeZone: zone }).format(new Date()),
    total: all.filter((r) => r.distanceM <= radius).length, items,
    source: { id: 'openstreetmap', name: 'OpenStreetMap', attribution: '© OpenStreetMap-Mitwirkende', license: 'ODbL', url: 'https://www.openstreetmap.org/copyright' },
    retryAfterSeconds: null, hint: null,
  };
}

/** Orte im Umkreis (#109) für Vorschau und Tests: feste Lissabonner Auswahl, Filter wie im Backend. */
/** Im Mock hochgeladene Bestätigungen (Buchung importieren, #155). */
/** Geprüfte Importe: Reise, in die eingetragen wurde, oder `null` für „nicht übernommen“. */
const mockHandled = new Map<string, string | null>();
/** Erfundene Belege für die Prüfansicht. */
function mockDraft(id: string) {
  const none = { flights: [], journeys: [], tickets: [], stay: null, car: null, totalAmount: null, totalCurrency: null };
  if (id === 'imp-2') {
    return { id, fileName: 'Hotel-Scan.jpg', source: 'SCAN', tripId: null, airports: {}, hints: [],
      text: 'Hotel Baía Azul\nRua da Praia 7, Lagos\nReservierungsnummer: BA-20931\nAnreise: 15.02.2027 ab 15:00\nAbreise: 18.02.2027 bis 11:00',
      draft: { ...none, reference: 'BA-20931', stay: { name: 'Hotel Baía Azul', address: 'Rua da Praia 7, Lagos', checkInDate: '2027-02-15',
        checkInTime: '15:00:00', checkOutDate: '2027-02-18', checkOutTime: '11:00:00', phone: null, email: null } } };
  }
  const leg = (number: string, from: string, to: string, day: string, departureTime: string, arrivalTime: string) =>
    ({ number, from, to, departureDate: day, departureTime, arrivalDate: day, arrivalTime });
  return { id, fileName: 'Reiseplan.pdf', source: 'PDF', tripId: 't1', airports: { DUS: 'Düsseldorf', FAO: 'Faro' },
    text: 'Himmelblau Air\nReiseplan, Buchungscode H8LB3C\n\nHB 4410   Do, 11.02.2027\nDüsseldorf (DUS) – Faro (FAO)\nab 06:15   an 08:35\n\n'
      + 'HB 4411   Do, 18.02.2027\nFaro (FAO) – Düsseldorf (DUS)\nab 20:10   an 23:55\n\nGesamtpreis 318,40 EUR',
    hints: [{ field: 'flights.1.arrivalDate', message: 'Anderer Tag als die Abfahrt' }, { field: 'reference', message: 'Gleich wie die Flugnummer' }],
    draft: { ...none, reference: 'HB 4410', totalAmount: 318.4, totalCurrency: 'EUR', flights: [
      leg('HB 4410', 'DUS', 'FAO', '2027-02-11', '06:15:00', '08:35:00'),
      { ...leg('HB 4411', 'FAO', 'DUS', '2027-02-18', '20:10:00', '23:55:00'), arrivalDate: '2027-02-19' }] } };
}
const mockUploads: { id: string; at: number; [key: string]: unknown }[] = [];

export function mockSights(path: string): SightDto {
  const q = new URL(path, 'http://mock').searchParams;
  const lat = Number(q.get('lat')), lon = Number(q.get('lon'));
  const radius = Number(q.get('radius') ?? '2000');
  if (!Number.isFinite(lat) || Math.abs(lat) > 90 || !Number.isFinite(lon) || Math.abs(lon) > 180) {
    fail('Koordinaten müssen zwischen -90 und 90 bzw. -180 und 180 liegen.');
  }
  if (radius < 100 || radius > 5000) fail('Der Umkreis muss zwischen 100 und 5000 Metern liegen.');
  const setting = q.get('setting');
  const sort = q.get('sort') ?? 'distance';
  const wanted = q.getAll('category');
  // [Name, Kategorie, Label, drinnen, kostenlos, Rollstuhl, Wikidata, Öffnungszeiten, jetzt offen, Meter Nord, Meter Ost]
  const rows: [string, string, string, boolean | null, boolean | null, string | null, string | null, string | null, boolean | null, number, number][] = [
    ['Museu do Azulejo', 'museum', 'Museum', true, null, 'yes', 'Q1471529', 'Tu-Su 10:00-18:00', true, 180, 120],
    ['Miradouro da Graça', 'viewpoint', 'Aussichtspunkt', false, true, null, null, null, null, 260, -140],
    ['Sé de Lisboa', 'worship', 'Tempel, Kirche, Schrein', null, true, 'limited', 'Q858489', null, null, -420, 310],
    ['Jardim da Estrela', 'park', 'Park, Garten', false, true, 'yes', 'Q2620405', 'Mo-Su 07:00-24:00', true, 900, -1100],
    ['Castelo de São Jorge', 'historic', 'Historischer Ort', false, false, 'limited', 'Q614306', 'Mo-Su 09:00-21:00', true, 650, 520],
    ['Praia de Carcavelos', 'beach', 'Strand', false, true, null, null, null, null, -1500, -1600],
  ];
  const cos = Math.cos((lat * Math.PI) / 180);
  const all: SightItemDto[] = rows.map(([name, category, categoryLabel, indoor, free, wheelchair, wikidata, openingHours, openNow, north, east], i) => ({
    id: `node/${990_000 + i}`, name, category, categoryLabel, indoor, distanceM: Math.round(Math.hypot(north, east)),
    openingHours, openNow, free, wheelchair, known: wikidata != null, wikidata, website: null,
    mapUrl: `https://www.openstreetmap.org/node/${990_000 + i}`,
    latitude: lat + north / 111_320, longitude: lon + east / (111_320 * cos), address: null,
  })).filter((s) => s.distanceM <= radius).sort((a, b) => a.distanceM - b.distanceM);
  const counts = new Map<string, { code: string; label: string; count: number }>();
  all.forEach((s) => {
    const c = counts.get(s.category) ?? { code: s.category, label: s.categoryLabel, count: 0 };
    c.count++;
    counts.set(s.category, c);
  });
  let items = all.filter((s) => (!wanted.length || wanted.includes(s.category))
    && !(setting === 'indoor' && s.indoor === false) && !(setting === 'outdoor' && s.indoor === true)
    && (q.get('free') !== 'true' || s.free === true)
    && (q.get('wheelchair') !== 'true' || s.wheelchair === 'yes' || s.wheelchair === 'limited')
    && (q.get('open') !== 'true' || s.openNow === true));
  if (sort === 'known') items = [...items.filter((s) => s.known), ...items.filter((s) => !s.known)];
  const zone = 'Europe/Lisbon';
  return {
    status: 'ready', stale: false, refreshing: false, latitude: lat, longitude: lon, radiusM: radius,
    fetchedAt: new Date(Date.now() - 5 * 60_000).toISOString(), zone,
    localTime: new Intl.DateTimeFormat('de-DE', { hour: '2-digit', minute: '2-digit', timeZone: zone }).format(new Date()),
    total: all.length, categories: [...counts.values()], items,
    source: { id: 'openstreetmap', name: 'OpenStreetMap', attribution: '© OpenStreetMap-Mitwirkende', license: 'ODbL', url: 'https://www.openstreetmap.org/copyright' },
    retryAfterSeconds: null, hint: null,
  };
}

function isoAddDays(iso: string, n: number): string {
  const d = new Date(`${iso}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** Feste Kurse je Euro wie in einer EZB-Datei, damit Vorschau und Tests stabil bleiben (#110). */
const MOCK_PER_EUR: Record<string, number> = { EUR: 1, USD: 1.05, JPY: 160, GBP: 0.83, CHF: 0.94, THB: 36.5 };

export function mockExchangeRate(path: string) {
  const q = new URL(path, 'http://mock').searchParams;
  const from = (q.get('from') ?? '').toUpperCase();
  const to = (q.get('to') ?? '').toUpperCase();
  const f = MOCK_PER_EUR[from];
  const t = MOCK_PER_EUR[to];
  if (!f || !t) return null;
  return { from, to, rate: Number((t / f).toPrecision(10)), date: '2026-12-04', source: 'EZB' };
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

// Aktivitäten je Reisetag (#23): t1 Portugal (alles Euro), t3 Norwegen (Krone mit erfasstem Kurs), t2 nur ansehen
const activities: Record<string, ActivityDto[]> = {
  t1: [
    seedActivity('ac1', 't1', plusDays(65), 'Bootstour zur Benagil-Höhle', {
      startTime: '10:00:00', category: 'EXCURSION', placeName: 'Benagil', latitude: 37.0889, longitude: -8.4292,
      amount: 45, link: 'https://example.test/benagil', bookingStatus: 'BOOKED', notes: 'Tickets online vorbestellen',
    }),
    seedActivity('ac2', 't1', plusDays(65), 'Strandtag an der Praia de Marinha', {
      category: 'NATURE', placeName: 'Praia de Marinha', latitude: 37.0885, longitude: -8.4192, position: 1,
    }),
    seedActivity('ac3', 't1', plusDays(65), 'Abendessen in Ferragudo', { category: 'FOOD', placeName: 'Ferragudo', position: 2 }),
    seedActivity('ac4', 't1', plusDays(67), 'Markt in Portimão', {
      startTime: '09:00:00', category: 'SIGHTSEEING', placeName: 'Portimão', latitude: 37.1386, longitude: -8.5359,
    }),
  ],
  t3: [
    seedActivity('ac5', 't3', plusDays(97), 'Altstadt bummeln', {
      category: 'SIGHTSEEING', placeName: 'Bryggen, Bergen', latitude: 60.3976, longitude: 5.3246,
    }),
    // dieselben Zahlen wie TripsFlowIT: 4.500 NOK zu 0,085 sind 382,50 EUR
    seedActivity('ac6', 't3', plusDays(97), 'Fjordkurs', {
      startTime: '10:00:00', category: 'EXCURSION', placeName: 'Bergen', latitude: 60.392, longitude: 5.322,
      amount: 4500, currency: 'NOK', exchangeRate: 0.085, link: 'https://example.test/fjordkurs', bookingStatus: 'BOOKED',
      position: 1,
    }),
    seedActivity('ac7', 't3', plusDays(97), 'Bahn nach Voss', {
      startTime: '13:30:00', category: 'EXCURSION', placeName: 'Bergen Bahnhof', amount: 38,
      link: 'https://example.test/voss', bookingStatus: 'BOOKED', position: 2,
    }),
  ],
};

/** Vorhersage gibt es für heute und die nächsten 15 Tage; Tage dahinter fehlen in der Liste (wie beim Backend). */
const FORECAST_HORIZON_DAYS = 15;
const WAVE_CODES = [0, 1, 3, 61, 2, 0, 95];
const WAVE_RAIN = [0, 5, 20, 80, 10, 0, 60];

function isoPlusDays(isoDate: string, n: number): string {
  const d = new Date(`${isoDate}T12:00:00`);
  d.setDate(d.getDate() + n);
  return todayIso(d);
}
const isoDiffDays = (a: string, b: string) => Math.round((new Date(`${b}T12:00:00`).getTime() - new Date(`${a}T12:00:00`).getTime()) / 86_400_000);

function weatherCoords(q: URLSearchParams): { lat: number; lon: number; start: string; end: string } {
  const lat = Number(q.get('lat')), lon = Number(q.get('lon'));
  const start = q.get('start') ?? '', end = q.get('end') ?? '';
  if (!Number.isFinite(lat) || Math.abs(lat) > 90 || !Number.isFinite(lon) || Math.abs(lon) > 180) {
    fail('Ungültige Koordinaten (lat -90..90, lon -180..180).');
  }
  if (!/^\d{4}-\d{2}-\d{2}$/.test(start) || !/^\d{4}-\d{2}-\d{2}$/.test(end)) fail('Von- und Bis-Datum werden benötigt.');
  if (end < start) fail('Das Bis-Datum darf nicht vor dem Von-Datum liegen.');
  return { lat, lon, start, end };
}

const weatherZone = (lat: number, lon: number) => (lon < -5 ? 'Europe/Lisbon' : lat > 55 ? 'Europe/Oslo' : 'Europe/Vienna');

/** Wetter je Tag (#25): eine Welle aus Sonne, Wolken und Regen, vier Minuten alt – so zeigt die Karte „vor 4 Min.“. */
function mockDailyWeather(path: string): DailyForecastDto {
  const q = new URL(path, 'http://mock').searchParams;
  const { lat, lon, start, end } = weatherCoords(q);
  const today = todayIso();
  const horizonEnd = isoPlusDays(today, FORECAST_HORIZON_DAYS);
  const days: ForecastDayDto[] = [];
  for (let date = start; date <= end && date <= horizonEnd; date = isoPlusDays(date, 1)) {
    if (date < today) continue;
    const i = isoDiffDays(today, date);
    days.push({
      date, code: WAVE_CODES[i % 7], maxTempC: 24 + Math.round(Math.sin(i / 1.5) * 2), minTempC: 15 + Math.round(Math.cos(i / 2) * 2),
      precipitationMm: i % 6 === 3 ? 4 : 0, rainChance: WAVE_RAIN[i % 7], windSpeedKmh: 10 + (i % 5) * 3,
      // Tagesabschnitte (#128): morgens kühler, mittags am wärmsten, abends der Code des Tages
      parts: [
        { part: 'MORNING', tempC: 17 + (i % 3), code: 1, rainChance: Math.max(0, WAVE_RAIN[i % 7] - 20) },
        { part: 'MIDDAY', tempC: 24 + Math.round(Math.sin(i / 1.5) * 2), code: WAVE_CODES[i % 7], rainChance: WAVE_RAIN[i % 7] },
        { part: 'EVENING', tempC: 19 + (i % 2), code: i % 4 === 0 ? 3 : 0, rainChance: Math.max(0, WAVE_RAIN[i % 7] - 10) },
      ],
    });
  }
  return {
    status: 'ready', stale: false, latitude: lat, longitude: lon, timezone: weatherZone(lat, lon),
    fetchedAt: new Date(Date.now() - 4 * 60_000).toISOString(), horizonEnd, days, hint: null,
  };
}

function mockClimate(path: string): ClimateDto {
  const q = new URL(path, 'http://mock').searchParams;
  const { lat, lon, start, end } = weatherCoords(q);
  if (isoDiffDays(start, end) > 20) fail('Der Zeitraum für das typische Wetter darf höchstens 21 Tage umfassen.');
  return {
    latitude: lat, longitude: lon, start, end, years: 3, totalDays: isoDiffDays(start, end) + 1,
    avgMaxC: 26.4, avgMinC: 17.1, rainyDays: 1.3, fetchedAt: new Date(Date.now() - 55 * 60_000).toISOString(),
  };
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

const MAX_ACTIVITIES = 200;
type ActivitySeed = Partial<Omit<ActivityDto, 'id' | 'tripId' | 'date' | 'title' | 'tripCurrency'>>;

function seedActivity(id: string, tripId: string, date: string, title: string, over: ActivitySeed): ActivityDto {
  const trip = trips.find((t) => t.id === tripId)!;
  const a: ActivityDto = {
    id, tripId, date, title, startTime: null, category: 'OTHER', placeName: null, latitude: null, longitude: null,
    amount: null, currency: null, exchangeRate: null, amountInTripCurrency: null, bookingStatus: 'OPEN', link: null,
    notes: null, position: 0, createdAt: '2026-11-20T10:00:00.000Z', tripCurrency: trip.currency, ...over,
  };
  // mit Preis gilt ohne Angabe die Reiserwährung (Kurs 1), wie das Backend antwortet
  const currency = a.amount != null ? a.currency ?? trip.currency : null;
  const exchangeRate = currency != null ? (currency === trip.currency ? 1 : a.exchangeRate ?? 1) : null;
  return Object.assign(a, {
    currency, exchangeRate,
    amountInTripCurrency: a.amount != null && exchangeRate != null ? Math.round(a.amount * exchangeRate * 100) / 100 : null,
  });
}

/** Ladeordnung des Backends: Tag, Uhrzeit (ohne Uhrzeit danach), Folge, ID. */
function sortActivities(list: ActivityDto[]): ActivityDto[] {
  // ohne localeCompare: '~' (ohne Uhrzeit) muss in der Zeichenfolge nach den Ziffern stehen
  const byText = (x: string, y: string) => (x < y ? -1 : x > y ? 1 : 0);
  return [...list].sort((a, b) => byText(a.date, b.date)
    || byText(a.startTime ?? '~', b.startTime ?? '~')
    || a.position - b.position || byText(a.id, b.id));
}

/** Nächste freie Stelle eines Tages wie im Backend (ActivityService.nextPosition): höchste Position + 1. */
function nextPosition(list: ActivityDto[], date: string, exceptId: string | null): number {
  return Math.max(-1, ...list.filter((a) => a.date === date && a.id !== exceptId).map((a) => a.position)) + 1;
}

/** Details aus der Eingabe, mit denselben Prüfungen wie das Backend (ActivityService, ActivityCost). */
function activityDetails(trip: TripDto, body: ActivityInput) {
  if (!trip.startDate || !trip.endDate) fail('Die Reise hat noch keinen Zeitraum – lege zuerst die Reisetage fest.');
  const date = String(body.date ?? '');
  if (!date) fail('Das Datum der Aktivität fehlt.');
  if (date < trip.startDate || date > trip.endDate) {
    fail(`Das Datum ${date} liegt nicht im Reisezeitraum (${trip.startDate} bis ${trip.endDate}).`);
  }
  const title = String(body.title ?? '').trim();
  if (!title) fail('Der Titel der Aktivität fehlt.');
  if (body.link && !/^https?:\/\/\S+$/i.test(body.link)) fail('Der Link muss mit http:// oder https:// beginnen.');
  // Ohne Preis bleiben Währung, Kurs und Betrag in Reiserwährung leer – wie in der Antwort des Backends
  let amount = body.amount ?? null;
  let currency: string | null = null;
  let exchangeRate: number | null = null;
  let amountInTripCurrency: number | null = null;
  if (amount != null) {
    if (amount <= 0) fail('Die Kosten müssen größer als 0 sein.');
    amount = Math.round(amount * 100) / 100;
    currency = (body.currency || trip.currency).trim().toUpperCase();
    if (!/^[A-Z]{3}$/.test(currency)) fail('Währung als ISO-4217-Code angeben, z. B. EUR.');
    exchangeRate = body.exchangeRate ?? null;
    if (currency === trip.currency) {
      if (exchangeRate != null && exchangeRate !== 1) fail('Kosten in Reiserwährung haben den Kurs 1 – ein abweichender Kurs passt nicht dazu.');
      exchangeRate = 1;
    } else if (exchangeRate == null) {
      fail(`Für Kosten in ${currency} fehlt der Kurs: 1 ${currency} = ? ${trip.currency}.`);
    }
    amountInTripCurrency = Math.round(amount * exchangeRate * 100) / 100;
  }
  return {
    date, startTime: body.startTime ?? null, title, category: body.category ?? 'OTHER', placeName: body.placeName ?? null,
    latitude: body.latitude ?? null, longitude: body.longitude ?? null, amount, currency, exchangeRate,
    amountInTripCurrency, bookingStatus: body.bookingStatus ?? 'OPEN', link: body.link ?? null, notes: body.notes ?? null,
    tour: mockTour(body),
  };
}

/** Wie das Backend: nur bei Kategorie TOUR, höchstens 20 Stopps, jeder Stopp mit Namen. */
function mockTour(body: ActivityInput) {
  if (body.category !== 'TOUR' || !body.tour) return null;
  const stops = (body.tour.stops ?? []).map((s) => ({
    name: String(s.name ?? '').trim(), latitude: s.latitude ?? null, longitude: s.longitude ?? null,
    time: s.time ?? null, note: s.note ?? null,
  }));
  if (stops.length > 20) fail('Eine Tour hat höchstens 20 Stopps.');
  if (stops.some((s) => !s.name)) fail('Jeder Stopp braucht einen Namen.');
  if (stops.some((s) => s.time && !/^\d{2}:\d{2}(:\d{2})?$/.test(s.time))) fail('Die Uhrzeit eines Stopps passt nicht.');
  const endPlaceName = body.tour.endPlaceName?.trim() || null;
  return {
    endPlaceName, endLatitude: endPlaceName ? body.tour.endLatitude ?? null : null,
    endLongitude: endPlaceName ? body.tour.endLongitude ?? null : null, stops,
  };
}

export async function mockRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  await new Promise((r) => setTimeout(r, 60));
  const method = (init.method ?? 'GET').toUpperCase();
  const body = init.body ? JSON.parse(String(init.body)) : {};
  let m: RegExpMatchArray | null;
  // Wie über HTTP: Aufrufer bekommen Kopien, keine gemeinsamen Objekte (sonst sieht Vue Änderungen nicht).
  const ok = (v: unknown) => (v === undefined ? undefined : structuredClone(v)) as T;

  // Web Push (#28)
  if (path === '/api/v1/push/key' && method === 'GET') {
    return ok({ publicKey: 'BMockKey-ist-im-Mock-beliebig-und-wird-nie-geprueft_1234567890' });
  }
  if (path === '/api/v1/push/subscriptions' && method === 'GET') return ok(pushDevices);
  if (path === '/api/v1/push/subscriptions' && method === 'PUT') {
    const existing = pushDevices.find((d) => d.endpoint === body.endpoint);
    const device: PushSubscriptionDto = {
      endpoint: String(body.endpoint), userAgent: String(body.userAgent ?? ''), createdAt: new Date().toISOString(), lastSuccessAt: null,
    };
    if (existing) Object.assign(existing, device); else pushDevices.push(device);
    return ok(device);
  }
  if (path === '/api/v1/push/subscriptions' && method === 'DELETE') {
    const i = pushDevices.findIndex((d) => d.endpoint === body.endpoint);
    if (i >= 0) pushDevices.splice(i, 1);
    return ok(undefined);
  }
  if (path === '/api/v1/push/test' && method === 'POST') {
    return ok({ sent: pushDevices.length, failed: 0 });
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/notifications\/settings$/))) {
    const trip = trips.find((x) => x.id === m![1]);
    if (!trip) throw new Error('Trip nicht gefunden');
    if (!participants[m[1]]?.some((p) => p.userId === ME)) throw new Error('Kein Zugriff auf diese Reise');
    if (method === 'GET') return ok({ enabled: pushSettings[m[1]] ?? true } satisfies NotificationSettingsDto);
    if (method === 'PUT') { pushSettings[m[1]] = Boolean(body.enabled); return ok({ enabled: pushSettings[m[1]] } satisfies NotificationSettingsDto); }
  }

  if (path === '/api/v1/me') {
    return ok({ userId: ME, displayName: NAMES[ME], email: 'anna@example.com' } satisfies MeDto);
  }
  if (path === '/api/v1/trips' && method === 'GET') return ok(trips);
  if (path === '/api/v1/trips' && method === 'POST') {
    const trip: TripDto = { id: `t${++seq}`, status: 'IDEA', currency: 'EUR', organizerId: ME, periods: [], ...body };
    // Mit Zeitraum angelegt: der ist der bevorzugte mögliche Zeitraum (#17)
    if (trip.startDate && trip.endDate) {
      trip.periods = [{ id: `po${++seq}`, startDate: trip.startDate, endDate: trip.endDate, preferred: true }];
    }
    trips.unshift(trip);
    participants[trip.id] = [{ tripId: trip.id, userId: ME, role: 'OWNER', displayName: NAMES[ME] }];
    expenses[trip.id] = []; packing[trip.id] = packingWithDefaults(); // Standard-Vorlagen (#50)
    return ok(trip);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (method === 'GET') return ok(trip);
    if (method === 'PUT') {
      // PUT ersetzt die Stammdaten; fehlende Felder heißen „nicht gesetzt“ (wie über HTTP)
      const rest = body as Record<string, unknown>;
      for (const key of ['title', 'version']) {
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
    if (method === 'DELETE') {
      trips.splice(trips.indexOf(trip), 1);
      delete accommodation[trip.id]; delete routes[trip.id]; delete activities[trip.id];
      delete deadlineMarks[trip.id]; delete reminderDays[trip.id];
      return ok(undefined);
    }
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
    // Gebuchte Unterkunfts-Optionen und Strecken zählen (#19, #21)
    if (status === 'BOOKED' && !(accommodation[trip.id] ?? []).some((o) => o.status === 'BOOKED') && !(routes[trip.id] ?? []).length) {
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
  if (path.startsWith('/api/v1/exchange-rates')) {
    const rate = mockExchangeRate(path);
    if (!rate) fail('Für diese Währung gibt es keinen Tageskurs der EZB.');
    return ok(rate);
  }
  if (path.startsWith('/api/v1/holidays')) return ok(mockHolidays(path));
  if (path.startsWith('/api/v1/restaurants')) return ok(mockRestaurants(path));
  if (path.startsWith('/api/v1/sights')) return ok(mockSights(path));
  if (path.startsWith('/api/v1/briefing')) {
    return ok({
      countryCode: 'PT', countryName: 'Portugal', currency: 'EUR', currencyName: 'Euro',
      facts: { code: 'PT', plugs: ['C', 'F'], voltage: '230', frequency: '50', general: '112', police: '112', ambulance: '112', fire: '112', tipping: 'ROUND', tippingNote: 'Aufrunden; im Restaurant 5–10 %.' },
      sections: [{ title: 'Sicherheit', text: 'Portugal gilt als sicheres Reiseland. In Lissabon auf Taschendiebe in der Straßenbahn 28 achten.' }],
      wikivoyage: { title: 'Portugal', language: 'de', url: 'https://de.wikivoyage.org/wiki/Portugal', license: 'CC BY-SA 4.0' },
      hint: null,
      rules: { status: 'OK', sourceUrl: 'https://de.wikivoyage.org/wiki/Portugal', items: [
        'Kirchen nur mit bedeckten Schultern und Knien besuchen.',
        'Portugiesen nicht auf Spanisch ansprechen – lieber Englisch.',
        'In Lissabon in vollen Straßenbahnen auf Taschendiebe achten.',
      ] },
    });
  }
  if (path.startsWith('/api/v1/booking-imports')) {
    if (method === 'POST' && path === '/api/v1/booking-imports') {
      const b = JSON.parse(String(init.body ?? '{}')) as { fileName?: string | null; tripId?: string | null };
      const created = { id: crypto.randomUUID(), status: 'QUEUED', tripId: b.tripId ?? null, fileName: b.fileName ?? null, source: null,
        message: null, items: [] as { kind: string; id: string; summary: string }[], createdAt: new Date().toISOString(), finishedAt: null as string | null };
      mockUploads.push({ ...created, at: Date.now() });
      return ok(created);
    }
    const one = /^\/api\/v1\/booking-imports\/([^/]+)(\/draft|\/enter)?$/.exec(path);
    if (one && mockHandled.has(one[1])) throw Object.assign(new Error('Bei diesem Import gibt es nichts mehr zu prüfen.'), { status: 409 });
    if (one && method === 'GET' && one[2] === '/draft') return ok(mockDraft(one[1]));
    if (one && method === 'POST' && one[2] === '/enter') {
      const b = JSON.parse(String(init.body ?? '{}')) as { tripId: string };
      mockHandled.set(one[1], b.tripId);
      return ok({ id: one[1], status: 'DONE', tripId: b.tripId, message: null, items: [] });
    }
    if (one && method === 'DELETE') {
      mockHandled.set(one[1], null);
      return ok(undefined);
    }
    const retried = /^\/api\/v1\/booking-imports\/([^/]+)\/retry$/.exec(path);
    if (method === 'POST' && retried) {
      const again = { id: retried[1], status: 'QUEUED', tripId: null, fileName: null, source: null, message: null,
        items: [] as { kind: string; id: string; summary: string }[], createdAt: new Date().toISOString(), finishedAt: null as string | null };
      mockUploads.push({ ...again, at: Date.now() });
      return ok(again);
    }
    // Hochgeladenes ist im Mock nach 5 Sekunden „gelesen“: zwei Flüge zum Prüfen
    const uploads = mockUploads.map((u) => (Date.now() - u.at > 5000
      ? { ...u, status: 'NEEDS_REVIEW', source: 'PDF', finishedAt: new Date().toISOString(), recognized: '2 Flüge', hints: 2 }
      : u));
    return ok([...uploads, 
      { id: 'imp-1', status: 'DONE', tripId: 't1', fileName: 'Lufthansa-Bestaetigung.pdf', source: 'PDF', message: null,
        items: [{ kind: 'ROUTE', id: 'r-imp-1', summary: 'Flug LH 1172 FRA → LIS am 20.12.' }, { kind: 'ROUTE', id: 'r-imp-2', summary: 'Flug LH 1173 LIS → FRA am 27.12.' }],
        createdAt: '2026-12-06T08:10:00Z', finishedAt: '2026-12-06T08:12:00Z' },
      { id: 'imp-2', status: 'NEEDS_REVIEW', tripId: null, fileName: 'Hotel-Scan.jpg', source: 'SCAN', message: null,
        items: [], createdAt: '2026-12-06T08:20:00Z', finishedAt: '2026-12-06T08:23:00Z', recognized: '1 Unterkunft', hints: 0 },
      { id: 'imp-3', status: 'NEEDS_REVIEW', tripId: 't1', fileName: 'Reiseplan.pdf', source: 'PDF', message: null,
        items: [], createdAt: '2026-12-06T08:30:00Z', finishedAt: '2026-12-06T08:33:00Z', recognized: '2 Flüge', hints: 2 },
      { id: 'imp-4', status: 'FAILED', tripId: 't1', fileName: 'Mietwagen.pdf', source: 'PDF',
        message: 'Das Sprachmodell hat nicht rechtzeitig geantwortet. Bitte von Hand eintragen oder später noch einmal hochladen.',
        items: [], createdAt: '2026-12-06T08:40:00Z', finishedAt: '2026-12-06T08:41:00Z', retryable: true },
    ].filter((i) => !mockHandled.has(i.id) || mockHandled.get(i.id) !== null)
      .map((i) => (mockHandled.has(i.id) ? { ...i, status: 'DONE', tripId: mockHandled.get(i.id) } : i)));
  }
  if (/\/booking-reviews/.test(path)) {
    if (method === 'DELETE') return ok(undefined);
    return ok(path.includes('/trips/t1/') ? [
      { kind: 'ROUTE', itemId: 'r-imp-1', importId: 'imp-1', source: 'PDF', summary: 'Flug LH 1172 FRA → LIS am 20.12.', createdAt: '2026-12-06T08:12:00Z' },
    ] : []);
  }
  if (path.startsWith('/api/v1/night-runs')) return ok({ available: true, startedAt: method === 'POST' ? new Date().toISOString() : null });
  if (path.startsWith('/api/v1/sight-profiles')) {
    if (method !== 'GET') return ok(undefined);
    const ids = new URL(path, 'http://mock').searchParams.getAll('id');
    return ok(ids.slice(0, 3).map((id, n) => ({
      id, status: 'OK', duration: ['1–3 h', 'unter 1 h', 'halber Tag'][n],
      traits: [['aussicht', 'romantisch'], ['ruhig', 'lokal'], ['regentag', 'familie']][n],
      description: n === 0 ? 'Aussichtspunkt über der Altstadt mit Blick auf den Fluss; beliebt zum Sonnenuntergang.' : null,
      sourceUrl: n === 0 ? 'https://de.wikipedia.org/wiki/Lissabon' : null,
    })));
  }
  if (path.startsWith('/api/v1/packing-suggestions')) {
    return ok({ key: 'mock', status: 'OK', suggestions: [
      { item: 'Bequeme Schuhe mit Profil', reason: 'Steile, glatte Pflastergassen in Lissabon.' },
      { item: 'Leichte Regenjacke', reason: 'Im Dezember regnet es oft.' },
    ] });
  }
  if (path.startsWith('/api/v1/menus')) {
    if (method !== 'GET') return ok(undefined);
    // Vorschau: zwei Lokale mit ausgewerteter Karte, eins vorgemerkt (#116)
    const ids = new URL(path, 'http://mock').searchParams.getAll('id');
    const known: Record<string, MenuInfoDto> = {
      'node/880000': { id: 'node/880000', status: 'OK', menuUrl: 'https://example.org/speisekarte', currency: 'EUR', priceTypical: 16.5, priceLevel: 2, priceCount: 24, checkedAt: '2026-12-05T02:20:00Z', items: [
        { original: 'Amêijoas à Bulhão Pato 14,50 €', german: 'Venusmuscheln in Knoblauch und Koriander', section: 'Vorspeise', price: 14.5, currency: 'EUR' },
        { original: 'Bacalhau à Brás 16,50 €', german: 'Stockfisch mit Kartoffelstroh und Ei', section: 'Hauptgericht', price: 16.5, currency: 'EUR' },
        { original: 'Arroz de Marisco 21,00 €', german: 'Meeresfrüchtereis', section: 'Hauptgericht', price: 21, currency: 'EUR' },
        { original: 'Pastel de Nata 1,80 €', german: 'Puddingtörtchen', section: 'Dessert', price: 1.8, currency: 'EUR' },
        { original: 'Vinho Verde (copo) 4,00 €', german: 'Grüner Wein (Glas)', section: 'Getraenk', price: 4, currency: 'EUR' },
      ] },
      'node/880002': { id: 'node/880002', status: 'OK', menuUrl: 'https://example.org/menu.pdf', currency: 'EUR', priceTypical: 11.9, priceLevel: 1, priceCount: 18, checkedAt: '2026-12-05T02:22:00Z' },
      'node/880003': { id: 'node/880003', status: 'QUEUED', menuUrl: null, currency: null, priceTypical: null, priceLevel: null, priceCount: null, checkedAt: null },
    };
    return ok(ids.map((id) => known[id]).filter(Boolean));
  }
  if (path.startsWith('/api/v1/wiki-summary')) {
    const id = new URL(path, 'http://mock').searchParams.get('wikidata') ?? '';
    return ok(id === 'Q1471529' ? {
      wikidata: id, title: 'Museu Nacional do Azulejo', language: 'de', languages: 24, license: 'CC BY-SA 4.0',
      extract: 'Das Museu Nacional do Azulejo in Lissabon zeigt die Geschichte der portugiesischen Fliesenkunst vom 15. Jahrhundert bis heute.',
      url: 'https://de.wikipedia.org/wiki/Museu_Nacional_do_Azulejo',
    } : undefined);
  }
  if (path.startsWith('/api/v1/weather/daily')) return ok(mockDailyWeather(path));
  if (path.startsWith('/api/v1/weather/estimate')) {
    // Schätzung aus Vorjahren (#130): ruhige Sommerwerte, Regen an wenigen Tagen
    const q = new URL(path, 'http://mock').searchParams;
    const days = [];
    for (let d = q.get('start') ?? ''; d && d <= (q.get('end') ?? ''); d = isoAddDays(d, 1)) {
      const i = Number(d.slice(-2));
      days.push({ date: d, code: i % 5 === 0 ? 61 : 2, maxTempC: 26 + (i % 3), minTempC: 17 + (i % 2), rainShare: i % 5 === 0 ? 38 : 10, samples: 21, parts: [
        { part: 'MORNING', tempC: 19 + (i % 2), code: 1, rainChance: 5 },
        { part: 'MIDDAY', tempC: 26 + (i % 3), code: i % 5 === 0 ? 61 : 2, rainChance: i % 5 === 0 ? 33 : 10 },
        { part: 'EVENING', tempC: 21, code: 2, rainChance: 10 },
      ] });
    }
    return ok({ latitude: Number(q.get('lat')), longitude: Number(q.get('lon')), years: 3, fetchedAt: new Date().toISOString(), days });
  }
  if (path.startsWith('/api/v1/weather/climate')) return ok(mockClimate(path));
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/participants(?:\/([^/]+))?$/))) {
    const list = participants[m[1]] ?? [];
    if (method === 'GET') return ok(list);
    const p = list.find((x) => x.userId === m![2]);
    if (method === 'PUT' && p) { p.role = body.role as Role; return ok(p); }
    if (method === 'DELETE' && p) { list.splice(list.indexOf(p), 1); return ok(undefined); }
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/invitations(?:\/([^/]+))?$/))) {
    const list = (invitations[m[1]] ??= []);
    if (method === 'GET') return ok(list);
    if (method === 'DELETE') {
      const i = list.findIndex((x) => x.token === decodeURIComponent(m![2] ?? ''));
      if (i < 0) throw new Error('Einladung nicht gefunden.');
      list.splice(i, 1);
      return ok(undefined);
    }
    const created = { token: `demo-token-${list.length + 1}`, role: body.role as Role, expiresAt: new Date(Date.now() + 7 * 864e5).toISOString() } satisfies InvitationDto;
    list.unshift(created);
    return ok(created);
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
  // Packlisten-Vorlagen (#50): immer nur die eigenen. Vor der allgemeinen Packlisten-Regel, weil deren Pfade
  // mit /packing/… beginnen.
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/packing\/templates(?:\/([^/]+))?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if ((participants[trip.id] ?? []).find((p) => p.userId === ME)?.role === 'VIEWER') {
      fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    }
    const list = (packing[trip.id] ??= []);
    if (!m[2]) return ok(deriveTemplate(body.name, list));
    return ok(attachTemplate(m[2], list));
  }
  if (path === '/api/v1/packing/templates/settings') {
    if (method === 'PUT') return ok({ defaultTemplateIds: saveTemplateDefaults(body.defaultTemplateIds) });
    return ok({ defaultTemplateIds: [...packingTemplateDefaults] });
  }
  if ((m = path.match(/^\/api\/v1\/packing\/templates(?:\/([^/]+))?(?:\/items(?:\/([^/]+))?)?$/))) {
    if (!m[1]) {
      if (method === 'POST') return ok(createTemplate(body.name));
      return ok(packingTemplates);
    }
    const template = templateById(m[1]); // fremde oder unbekannte IDs: nicht gefunden
    if (!m[2] && method === 'PUT') return ok(renameTemplate(template.id, body.name));
    if (!m[2] && method === 'DELETE') { deleteTemplate(template.id); return ok(undefined); }
    if (m[2] === 'order' && method === 'PUT') return ok(reorderTemplateItems(template.id, body.itemIds));
    if (!m[2] && method === 'POST') return ok(addTemplateItem(template.id, body.text));
    if (m[2] && method === 'PUT') return ok(renameTemplateItem(template.id, m[2], body.text));
    if (m[2] && method === 'DELETE') { removeTemplateItem(template.id, m[2]); return ok(undefined); }
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/packing\/share-links(?:\/([^/]+))?$/))) {
    const links = (packingShareLinks[m[1]] ??= []);
    if (method === 'POST') { const link = { id: `psl${++seq}`, createdAt: new Date().toISOString() }; links.push(link); return ok({ ...link, token: body.token }); }
    if (method === 'DELETE') { packingShareLinks[m[1]] = links.filter((x) => x.id !== m![2]); return ok(undefined); }
    return ok(links);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/packing(?:\/([^/]+)(\/toggle)?)?$/))) {
    const list = (packing[m[1]] ??= []);
    if (method === 'POST' && !m[2]) { const it = { id: `p${++seq}`, text: body.text, checked: false, position: list.length }; list.push(it); return ok(it); }
    const it = list.find((x) => x.id === m![2]);
    if (it && m[3]) { it.checked = !it.checked; return ok(it); }
    if (it && method === 'DELETE') { list.splice(list.indexOf(it), 1); return ok(undefined); }
    return ok(list);
  }
  // Aktivitäten je Reisetag (#23): alle Teilnehmer lesen, OWNER und EDITOR ändern
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/activities(?:\/([^/]+))?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const list = (activities[trip.id] ??= []);
    if (method === 'GET') return ok(sortActivities(list));
    if (method === 'POST') {
      if (list.length >= MAX_ACTIVITIES) fail(`Mehr als ${MAX_ACTIVITIES} Aktivitäten passen nicht an eine Reise – lösche zuerst eine.`);
      const details = activityDetails(trip, body as ActivityInput);
      // wie beim Backend: neue Einträge kommen hinter die höchste Position ihres Tags (nicht auf die Anzahl –
      // nach einem Löschen wäre die sonst schon vergeben)
      const created = {
        ...details, id: `ac${++seq}`, tripId: trip.id, tripCurrency: trip.currency,
        position: nextPosition(list, details.date, null), createdAt: new Date().toISOString(),
      };
      list.push(created);
      return ok(created);
    }
    if (method === 'PUT' && m[2] === 'order') {
      const date = String(body.date ?? '');
      const day = sortActivities(list).filter((a) => a.date === date);
      const ids: string[] = Array.isArray(body.ids) ? body.ids : [];
      // die Folge muss genau die Aktivitäten dieses Tages enthalten, sonst blieben beim Rest Lücken
      const complete = ids.length === day.length && new Set(ids).size === ids.length && ids.every((id) => day.some((a) => a.id === id));
      if (!complete) fail('Die Reihenfolge passt nicht zu den Aktivitäten dieses Tages – bitte neu laden.');
      ids.forEach((id, i) => { day.find((a) => a.id === id)!.position = i; });
      return ok(sortActivities(list).filter((a) => a.date === date));
    }
    const activity = list.find((x) => x.id === m![2]) ?? fail('Aktivität nicht gefunden.');
    if (method === 'PUT') {
      const details = activityDetails(trip, body as ActivityInput);
      // die Folge bleibt nur, wenn der Tag gleich bleibt; Anlegezeitpunkt und ID bleiben immer
      const position = details.date === activity.date ? activity.position : nextPosition(list, details.date, activity.id);
      Object.assign(activity, details, { position });
      return ok(activity);
    }
    if (method === 'DELETE') {
      list.splice(list.indexOf(activity), 1);
      return ok(undefined);
    }
    return ok(activity);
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
  // Flughafen-Verzeichnis (#21): ein bekannter IATA-Code wird zu Name, Stadt und Koordinaten aufgelöst
  if (method === 'GET' && (m = path.match(/^\/api\/v1\/airports\/([^/?]+)$/))) {
    const code = decodeURIComponent(m[1]).trim().toUpperCase();
    const airport = AIRPORTS[code] ?? fail(`Flughafen nicht im Verzeichnis: ${code}`);
    return ok({ iata: code, ...airport } satisfies AirportDto);
  }
  // Transfer (#212, #17): Schätzung und erfundene Fahrten der Linie 25 alle 30 Minuten; nachts fährt nichts
  if (method === 'GET' && path.startsWith('/api/v1/transfers')) {
    const q = new URL(path, 'http://mock').searchParams;
    const n = (k: string) => Number(q.get(k));
    const meters = distanceM({ lat: n('fromLat'), lon: n('fromLon') }, { lat: n('toLat'), lon: n('toLon') });
    const maps = `https://www.google.com/maps/dir/?api=1&origin=${n('fromLat')},${n('fromLon')}&destination=${n('toLat')},${n('toLon')}`;
    // wie im Backend: die ersten 10 km Stadttempo, danach schneller (m je Minute, Luftlinie)
    const minutes = (city: number, far: number) => Math.round(Math.min(meters, 10_000) / city + Math.max(0, meters - 10_000) / far);
    if (!path.startsWith('/api/v1/transfers/direct')) {
      return ok([
        { mode: 'TAXI', minutes: Math.max(5, minutes(400, 1100)), meters: Math.round(meters * 1.3), note: 'Fahrzeit ohne Verkehr und Wartezeit.', mapsUrl: `${maps}&travelmode=driving` },
        { mode: 'TRANSIT', minutes: Math.max(10, minutes(300, 850)), meters: Math.round(meters * 1.3), note: 'Grobe Schätzung ohne Fahrplan.', mapsUrl: `${maps}&travelmode=transit` },
      ] satisfies TransferOptionDto[]);
    }
    const at = q.get('at')!;
    const back = q.get('arriveBy') === 'true';
    const windowStart = back ? shiftLocal(at, -240) : at;
    const base = { windowStart, windowEnd: shiftLocal(windowStart, 240), comparedDay: null, fetchedAt: new Date().toISOString() };
    if (meters > 60_000) return ok({ ...base, status: 'NO_LINE', rides: [] } satisfies DirectRidesDto);
    if (Number(at.slice(11, 13)) < 5) return ok({ ...base, status: 'NONE_IN_WINDOW', rides: [] } satisfies DirectRidesDto);
    const rides = [0, 30, 60].map((step) => {
      const boardAt = back ? shiftLocal(at, -42 - step) : shiftLocal(at, 12 + step);
      const alightAt = shiftLocal(boardAt, 36);
      const stops = ['Flughafen, Halt B', 'Rua do Mar'];
      return {
        mode: 'BUS' as const, line: '25', headsign: back ? 'Flughafen' : 'Strand', boardAt, alightAt, walkMinutes: 6,
        boardStop: back ? stops[1] : stops[0], alightStop: back ? stops[0] : stops[1],
        leaveAt: back ? shiftLocal(boardAt, -6) : boardAt, arriveAt: back ? alightAt : shiftLocal(alightAt, 6),
      };
    });
    return ok({ ...base, status: 'OK', rides } satisfies DirectRidesDto);
  }
  // Straßenroute (#78): erfundener Verlauf mit einem Knick, rund 25 % länger als die Luftlinie
  if (method === 'GET' && path.startsWith('/api/v1/driving-route?')) {
    const q = new URL(path, 'http://mock').searchParams;
    const n = (k: string) => Number(q.get(k));
    const from = { lat: n('fromLat'), lon: n('fromLon') };
    const to = { lat: n('toLat'), lon: n('toLon') };
    const meters = Math.round(distanceM(from, to) * 1.25);
    const bend = { lat: (from.lat + to.lat) / 2 + (to.lon - from.lon) / 8, lon: (from.lon + to.lon) / 2 - (to.lat - from.lat) / 8 };
    return ok({ meters, minutes: Math.max(1, Math.round(meters / 1500)), source: 'OSRM', line: [from, bend, to] } satisfies DrivingRouteDto);
  }
  // Flugstatus (#159): der Beispielflug ist 25 Minuten verspätet
  if (method === 'GET' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/flight-status$/))) {
    return ok((routes[m[1]] ?? []).filter((r) => r.mode === 'FLIGHT' && r.number).map((r) => {
      const shift = (iso: string, min: number) => {
        const d = new Date(instant(iso) + min * 60_000);
        const off = iso.slice(-6);
        const sign = off[0] === '-' ? -1 : 1;
        const local = new Date(d.getTime() + sign * (Number(off.slice(1, 3)) * 60 + Number(off.slice(4))) * 60_000);
        return `${local.toISOString().slice(0, 19)}${off}`;
      };
      return {
        routeId: r.id, flight: r.number!, state: 'Delayed', cancelled: false, diverted: false, departed: false, arrived: false,
        plannedDeparture: r.departureAt, expectedDeparture: shift(r.departureAt, 25),
        plannedArrival: r.arrivalAt, expectedArrival: shift(r.arrivalAt, 25),
        departureDelayMinutes: 25, arrivalDelayMinutes: 25, departureGate: 'B12', departureTerminal: '1', arrivalTerminal: '2',
        checkedAt: new Date().toISOString(),
      } satisfies FlightStatusDto;
    }));
  }
  // Strecken (#21): alle Teilnehmer lesen, OWNER und EDITOR ändern
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/routes(?:\/([^/?]+))?(?:\?.*)?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const list = (routes[trip.id] ??= []);
    const byDeparture = (a: RouteDto, b: RouteDto) => instant(a.departureAt) - instant(b.departureAt) || a.createdAt.localeCompare(b.createdAt);
    // OWNER und EDITOR ändern, wie im Backend – ein VIEWER liest nur.
    if (method !== 'GET' && (participants[trip.id] ?? []).find((p) => p.userId === ME)?.role === 'VIEWER') {
      fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    }
    if (method === 'GET' && !m[2]) {
      const on = new URL(path, 'http://mock').searchParams.get('on'); // Tagesplan: Strecken dieses Tags (Abfahrt, Ankunft, unterwegs)
      return ok([...(on ? list.filter((r) => isOnDay(r, on)) : list)].sort(byDeparture));
    }
    if (method === 'POST' && !m[2]) {
      if (list.length >= MAX_ROUTES) fail(`Mehr als ${MAX_ROUTES} Strecken passen nicht an eine Reise – lösche zuerst eine.`);
      const created: RouteDto = { ...routeDetails(trip, body as RouteInput), id: `r${++seq}`, createdAt: new Date().toISOString() };
      list.push(created);
      return ok(created);
    }
    const route = list.find((x) => x.id === m![2]) ?? fail(`Strecke nicht gefunden: ${m![2]}`);
    if (method === 'PUT') { Object.assign(route, routeDetails(trip, body as RouteInput)); return ok(route); } // Anlegezeit bleibt
    if (method === 'DELETE') { list.splice(list.indexOf(route), 1); return ok(undefined); }
    return ok(route);
  }

  // Kosten verteilen (#27): alle Teilnehmer lesen; rechnet aus Budget und Ausgaben wie das Backend
  if (method === 'GET' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/cost-split$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    return ok(costSplitOf({
      items: summarize(costItems[trip.id] ?? []).items, expenses: expenses[trip.id] ?? [],
      participants: (participants[trip.id] ?? []).map((p) => p.userId),
      today: todayIso(), savingsDeadline: trip.startDate, currency: trip.currency,
    }));
  }
  // Kosten je Buchung (#26): alle Teilnehmer lesen, OWNER und EDITOR ändern
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/budget(?:\/items(?:\/([^/]+))?)?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const list = (costItems[trip.id] ??= []);
    if (method === 'GET' && !m[2]) return ok(summarize(list));
    if ((participants[trip.id] ?? []).find((p) => p.userId === ME)?.role === 'VIEWER') {
      fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    }
    if (method === 'POST' && !m[2]) {
      if (list.length >= MAX_COST_ITEMS) fail(`Höchstens ${MAX_COST_ITEMS} Kostenpositionen je Reise.`);
      // höchste vergebene Position + 1 (0 bei leerer Reise) – die Anzahl vergäbe nach dem Löschen eine Position doppelt
      const created = costItemDetails(trip, body as CostItemInput, `c${++seq}`, Math.max(-1, ...list.map((i) => i.position)) + 1);
      list.push(created);
      return ok(withTotals(created));
    }
    const item = list.find((x) => x.id === m![2]) ?? fail(`Kostenposition nicht gefunden: ${m![2]}`);
    if (method === 'PUT') Object.assign(item, costItemDetails(trip, body as CostItemInput, item.id, item.position));
    if (method === 'DELETE') { list.splice(list.indexOf(item), 1); return ok(undefined); }
    return ok(withTotals(item));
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
  // Fristen (#22): alle Teilnehmer lesen, OWNER und EDITOR setzen Häkchen und Abstände
  if (path === '/api/v1/deadlines' && method === 'GET') {
    const today = todayIso();
    const groups = trips
      .filter((t) => roleOf(t.id))
      .map((t) => ({ tripId: t.id, editable: roleOf(t.id) !== 'VIEWER', deadlines: mockDeadlines(t.id, today) }))
      .filter((g) => g.deadlines.length);
    const firstOpen = (g: { deadlines: DeadlineDto[] }) =>
      g.deadlines.filter((d) => d.status !== 'DONE').map((d) => d.dueOn).sort()[0] ?? '9999-99-99';
    groups.sort((a, b) => firstOpen(a).localeCompare(firstOpen(b)));
    return ok({ today, trips: groups } satisfies DeadlineOverviewDto);
  }
  if (method === 'GET' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/deadlines$/))) {
    trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    return ok(mockDeadlineList(m[1]));
  }
  if (method === 'PUT' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/deadlines\/settings$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (roleOf(trip.id) === 'VIEWER') fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    const days = (body as { daysBefore?: unknown }).daysBefore;
    if (!Array.isArray(days) || !days.length) fail('Mindestens ein Abstand in Tagen ist nötig.');
    if (days.length > 5) fail('Höchstens 5 Abstände sind möglich.');
    if (days.some((d) => !Number.isInteger(d) || d < 1 || d > 365)) fail('Jeder Abstand liegt zwischen 1 und 365 Tagen.');
    if (new Set(days).size !== days.length) fail('Abstände dürfen nicht doppelt vorkommen.');
    reminderDays[trip.id] = [...(days as number[])].sort((a, b) => b - a);
    return ok(mockDeadlineList(trip.id));
  }
  if (method === 'PUT' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/deadlines\/([^/]+)\/([^/]+)$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (roleOf(trip.id) === 'VIEWER') fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    const source = sourceDeadlines(trip.id).find((d) => d.kind === m![2] && d.referenceId === m![3])
      ?? fail('Frist nicht gefunden.');
    if (source.doneOn) fail('Diese Frist wird vom Fachmodul selbst als erledigt geführt – dort erledigen, nicht hier.');
    const marks = (deadlineMarks[trip.id] ??= {});
    if (body.done) marks[`${m[2]}:${m[3]}`] = todayIso();
    else delete marks[`${m[2]}:${m[3]}`];
    return ok(mockDeadlineList(trip.id));
  }
  // Heute erledigt (#222): je Reise die heute abgehakten Aktivitäten, vom Backend über Geräte hinweg geteilt
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/done-activities(?:\/([^/]+))?$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const done = (doneToday[trip.id] ??= new Set<string>());
    if (method === 'GET' && !m[2]) return ok([...done]);
    if (roleOf(trip.id) === 'VIEWER') fail('Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.');
    if (method === 'PUT' && m[2]) { done.add(m[2]); return ok(undefined); }
    if (method === 'DELETE' && m[2]) { done.delete(m[2]); return ok(undefined); }
  }
  // Erinnerungen an Ausflüge und Touren, je Person: Schalter, Vorlauf in Tagen und Uhrzeit
  if (path === '/api/v1/reminder-settings') {
    if (method === 'GET') return ok(reminderPrefs);
    if (method === 'PUT') {
      const b = body as { enabled?: unknown; daysBefore?: unknown; remindAt?: unknown };
      if (typeof b.enabled !== 'boolean') fail('enabled fehlt.');
      if (!Number.isInteger(b.daysBefore) || (b.daysBefore as number) < 0 || (b.daysBefore as number) > 2) fail('Der Vorlauf muss zwischen 0 und 2 Tagen liegen.');
      if (typeof b.remindAt !== 'string' || !/^\d{2}:00$/.test(b.remindAt)) fail('Die Erinnerung läuft zur vollen Stunde, zum Beispiel 20:00.');
      reminderPrefs = { enabled: b.enabled, daysBefore: b.daysBefore as number, remindAt: b.remindAt };
      return ok(reminderPrefs);
    }
  }
  // Urlaubstage (#33): Kontingent, Einträge und Empfehlung – alles nur für die eigene Person
  if (path === '/api/v1/leave/entries' && method === 'POST') {
    const date = String(body.date ?? '');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) fail('date fehlt.');
    if (body.kind !== 'LEAVE' && body.kind !== 'BLOCKED') fail('kind fehlt: LEAVE oder BLOCKED.');
    if (body.note != null && String(body.note).length > 500) fail('Der Hinweis darf höchstens 500 Zeichen lang sein.');
    return ok(addLeaveEntry(date, body.kind, body.note ? String(body.note) : null));
  }
  if (method === 'DELETE' && (m = path.match(/^\/api\/v1\/leave\/entries\/([^/]+)$/))) {
    removeLeaveEntry(m[1]);
    return ok(undefined);
  }
  if ((m = path.match(/^\/api\/v1\/leave\/years\/(\d{4})(?:\/(settings|entries|recommendations))?(?:\?.*)?$/))) {
    const year = Number(m[1]);
    if (year < 2000 || year > 2100) fail('Das Jahr muss zwischen 2000 und 2100 liegen.');
    const mine = (id: string) => roleOf(id) !== undefined;
    if (m[2] === 'settings' && method === 'PUT') {
      const allowanceDays = Number(body.allowanceDays);
      const workingDays = body.workingDays;
      if (!Number.isInteger(allowanceDays) || allowanceDays < 0 || allowanceDays > 366) fail('Das Urlaubskontingent muss zwischen 0 und 366 Tagen liegen.');
      if (!Array.isArray(workingDays) || !workingDays.length) fail('workingDays fehlt: mindestens ein Wochentag (1 = Montag … 7 = Sonntag).');
      const raw = String(body.subdivision ?? '').trim().toLowerCase();
      if (raw && !SUBDIVISIONS.includes(raw)) fail(`Unbekannte Feiertagsregion: ${raw}`);
      leaveSettings[year] = { year, allowanceDays, workingDays: [...(workingDays as number[])].sort((a, b) => a - b), subdivision: raw || null };
      return ok(leaveSettings[year]);
    }
    if (m[2] === 'entries' && method === 'GET') return ok(leaveEntriesOfYear(year));
    if (m[2] === 'recommendations' && method === 'GET') {
      const q = new URL(path, 'http://mock').searchParams;
      const days = q.get('days') === null ? undefined : Number(q.get('days'));
      if (days !== undefined && (!Number.isInteger(days) || days < 0)) fail('days darf nicht negativ sein.');
      const blocks = q.get('blocks') === null ? 1 : Number(q.get('blocks'));
      if (!Number.isInteger(blocks) || blocks < 1 || blocks > 4) fail('Blöcke: 1 bis 4.');
      return ok(recommendLeave(year, days, blocks, trips, mine, germanHolidays));
    }
    return ok(leaveOverview(year, trips, mine, germanHolidays));
  }
  if (method === 'GET' && (m = path.match(/^\/api\/v1\/leave\/trips\/([^/]+)$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (!roleOf(trip.id)) fail('Trip nicht gefunden.'); // wie im Backend: 404 statt 403 für Fremde
    return ok(tripLeaveCost(trip, germanHolidays));
  }
  return fail(`Mock: ${method} ${path} nicht implementiert`);
}
