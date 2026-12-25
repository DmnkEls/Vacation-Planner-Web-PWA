import { createIdbStorage } from '../lib/idbStorage';
import { ref } from 'vue';
import { config } from '../config';
import { refreshIfNeeded, SessionExpiredError, token } from '../auth/keycloak';
import { useSessionStore } from '../stores/session';
import { mockRequest } from '../mock/mockApi';
import { createOfflineClient, problemText, type HttpResult, type Send } from '../lib/offline';
import { reportApiError } from '../lib/errorReports';

const toResult = async (res: Response): Promise<HttpResult> => {
  const replay = res.headers.get('Idempotent-Replay') === 'true';
  const retry = res.headers.get('Retry-After');
  const retryAfter = retry !== null && /^\d+$/.test(retry.trim()) ? Number(retry) : undefined;
  if (res.status === 204 || res.headers.get('content-length') === '0') {
    return { status: res.status, data: undefined, replay, retryAfter };
  }
  const data = await res.json().catch(() => null);
  return { status: res.status, data, replay, retryAfter };
};

/**
 * Buchung importieren (#114): Datei und/oder Text direkt hochladen – nicht über die Offline-Warteschlange, die nur
 * JSON kennt. Ohne Netz scheitert es mit einer Meldung; die geteilte Datei bleibt bis dahin im Eingang.
 */
export async function uploadBooking(input: { file?: Blob; fileName?: string; text?: string; tripId?: string }): Promise<BookingImportDto> {
  if (config.mock) {
    return mockRequest<BookingImportDto>('/api/v1/booking-imports', {
      method: 'POST', body: JSON.stringify({ fileName: input.fileName ?? null, text: input.text ?? '', tripId: input.tripId ?? null }),
    });
  }
  await refreshIfNeeded();
  const form = new FormData();
  if (input.file) form.append('file', input.file, input.fileName ?? 'bestaetigung');
  if (input.text) form.append('text', input.text);
  if (input.tripId) form.append('tripId', input.tripId);
  const res = await fetch(`${config.apiBaseUrl}/api/v1/booking-imports`, {
    method: 'POST', headers: { Authorization: `Bearer ${token()}` }, body: form,
  });
  const result = await toResult(res);
  if (res.status >= 500) reportApiError('POST', '/api/v1/booking-imports', res.status);
  if (result.status >= 400) throw new Error(res.status === 413 ? 'Die Datei ist zu groß (höchstens 10 MB).' : problemText(result.data, result.status));
  return result.data as BookingImportDto;
}

/**
 * Offline-Start (#73): Die App wurde ohne Anmeldung aus dem Cache gestartet. Bis zur erneuten Anmeldung
 * gilt sie als offline – auch wenn das Gerät wieder Netz hat –, damit nichts ohne Token gesendet wird.
 */
let sessionReady = true;
/** Netzstatus des Geräts (unabhängig von der Sitzung), z. B. für „Wieder online – anmelden“. */
export const networkOnline = ref(typeof navigator === 'undefined' ? true : navigator.onLine);

/** Echter Netzzugriff (oder Mock). Wirft TypeError bei Netzfehler. */
const send: Send = async (method, path, body, extra) => {
  if (config.mock) {
    // Offline-Simulation für Entwicklung/Screenshots: localStorage 'vp.mockOffline' = '1'
    if (localStorage.getItem('vp.mockOffline') === '1') throw new TypeError('Failed to fetch');
    try {
      const data = await mockRequest<unknown>(path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
      return { status: 200, data };
    } catch (e) {
      // Fehler aus dem Mock tragen Status und Titel wie das Backend (ProblemDetail); sonst 400.
      const err = e as Error & { status?: number; title?: string };
      return { status: err.status ?? 400, data: { title: err.title, detail: err.message } };
    }
  }
  try {
    await refreshIfNeeded();
  } catch (e) {
    if (e instanceof SessionExpiredError) useSessionStore().expired = true;
    throw e;
  }
  const headers = new Headers(extra);
  headers.set('Authorization', `Bearer ${token()}`);
  if (body !== undefined) headers.set('Content-Type', 'application/json');
  const res = await fetch(`${config.apiBaseUrl}${path}`, {
    method,
    headers,
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  if (res.status >= 500) reportApiError(method, path, res.status);
  return toResult(res);
};

/** Cache und Warteschlange in IndexedDB (#76); `initStorage()` lädt sie vor dem Start der App. */
export const kv = createIdbStorage(typeof indexedDB === 'undefined' ? undefined : indexedDB, window.localStorage);

export const offline = createOfflineClient({
  send,
  storage: kv,
  isOnline: () => navigator.onLine && sessionReady,
  newId: () => crypto.randomUUID(),
  today: () => new Date().toISOString().slice(0, 10),
});

window.addEventListener('online', () => { networkOnline.value = true; offline.setOnline(sessionReady); });
window.addEventListener('offline', () => { networkOnline.value = false; offline.setOnline(false); });

/** Startet ohne gültige Sitzung aus dem Cache (#73): nur lesen und Änderungen vormerken. */
export function startWithoutSession(): void {
  sessionReady = false;
  offline.setOnline(false);
}

/** Lädt Cache und Warteschlange aus IndexedDB; vor allem anderen in main.ts aufrufen. */
export async function initStorage(): Promise<void> {
  await kv.hydrate();
  offline.reload();
}

/** Letzte bekannte Antwort eines Abrufs, ohne Netz; `undefined`, wenn es noch keine gibt. */
export const cachedGet = <T>(path: string): T | undefined => offline.getCache<T>(path);

/** Zuletzt geladener Nutzer – Voraussetzung für einen Offline-Start. */
export const cachedMe = () => offline.getCache<MeDto>('/api/v1/me');
// Regelmäßig versuchen, Wartendes zu senden (z. B. wenn der Server wieder erreichbar ist).
window.setInterval(() => { if (offline.pending.value.length) void offline.flush(); }, 30_000);

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const body = init.body ? JSON.parse(String(init.body)) : undefined;
  return offline.request<T>((init.method ?? 'GET').toUpperCase(), path, body);
}

/** Beim Abmelden: lokale Daten (Cache, Warteschlange) löschen. */
export const clearOfflineData = () => offline.clear();

const json = (method: string, body?: unknown): RequestInit => ({
  method,
  ...(body === undefined ? {} : { body: JSON.stringify(body) }),
});

export type Role = 'OWNER' | 'EDITOR' | 'VIEWER';

/** Lebenszyklus einer Reise (#15): Idee → reserviert → festgelegt → gebucht → archiviert. */
export type TripStatus = 'IDEA' | 'RESERVED' | 'PLANNED' | 'BOOKED' | 'ARCHIVED';

/** Erinnerungen an Ausflüge und Touren je Person; {@code remindAt} ist „HH:mm“. */
export interface ReminderSettings {
  enabled: boolean;
  daysBefore: number;
  remindAt: string;
}

/**
 * Möglicher Zeitraum einer Idee oder reservierten Reise (#17). Bei einer Idee ist ihr Zeitraum
 * immer der bevorzugte; höchstens einer ist bevorzugt. Ab „festgelegt“ gibt es keine mehr.
 */
export interface TripPeriodDto {
  id: string;
  startDate: string;
  endDate: string;
  preferred: boolean;
}

/** Gesetzlicher Feiertag (Deutschland, wahlweise mit Bundesland), siehe `api.listHolidays`. */
export interface HolidayDto {
  date: string;
  name: string;
}

/** Tageskurs als Vorschlag für ein Kursfeld (#110): 1 `from` = `rate` `to`, festgestellt am `date`. */
export interface ExchangeRateDto {
  from: string;
  to: string;
  rate: number;
  date: string;
  source: string;
}

export interface TripDto {
  id: string;
  title: string;
  destination?: string;
  latitude?: number | null;
  longitude?: number | null;
  startDate?: string;
  endDate?: string;
  status: TripStatus;
  currency: string;
  organizerId: string;
  /** Version für Konflikterkennung beim Bearbeiten (Optimistic Locking). */
  version?: number;
  /** Mögliche Zeiträume (#17): nur bei Ideen und reservierten Reisen, sonst leer. */
  periods?: TripPeriodDto[];
}

export interface TripInput {
  title: string;
  destination?: string;
  latitude?: number | null;
  longitude?: number | null;
  startDate?: string;
  endDate?: string;
  currency?: string;
  version?: number;
}

/** PUT ersetzt die Stammdaten; die Währung steht nur beim Anlegen fest. */
export interface TripUpdateInput extends Omit<TripInput, 'currency'> {
  /** true, wenn der Zeitraum einer gebuchten Reise bewusst geändert wird (sonst 422). */
  confirmPeriodChange?: boolean;
}

export interface SavingsPlanDto {
  id: string;
  tripId: string;
  userId: string;
  targetAmount: number;
  deadline: string;
  monthlyRate: number;
  currency: string;
  savedAmount: number;
  remaining: number;
  progress: number;
  goalReached: boolean;
}

export interface MeDto { userId: string; displayName: string; email?: string | null }
export interface ParticipantDto { tripId: string; userId: string; role: Role; displayName?: string | null }
export interface ExpenseDto {
  id: string;
  payerId: string;
  amount: number;
  description?: string | null;
  date?: string | null;
  participants: string[];
}
export interface BalanceDto { userId: string; balance: number }
export interface SettlementDto { from: string; to: string; amount: number }
export interface PackingItemDto { id: string; text: string; checked: boolean; position: number }
/** Link zum Teilen der Packliste (#211): der Klartext-Token kommt nur beim Anlegen zurück. */
export interface PackingShareLinkDto { id: string; createdAt: string }
export interface CreatedPackingShareLinkDto extends PackingShareLinkDto { token: string }
/** Packlisten-Vorlage (#50): private Liste des Nutzers, die sich an Reisen anhängen lässt (ADR-0026). */
export interface PackingTemplateItemDto { id: string; text: string; position: number }
export interface PackingTemplateDto { id: string; name: string; items: PackingTemplateItemDto[] }
/** Welche Vorlagen eine neue Reise von Anfang an befüllen (Reihenfolge zählt). */
export interface PackingTemplateSettingsDto { defaultTemplateIds: string[] }

export type OptionStatus = 'WATCHING' | 'FAVORITE' | 'DISCARDED' | 'BOOKED';
export type PriceUnit = 'TOTAL' | 'PER_NIGHT';
export type Board = 'NONE' | 'BREAKFAST' | 'HALF_BOARD' | 'FULL_BOARD' | 'ALL_INCLUSIVE';

/**
 * Unterbringung einer gebuchten Unterkunft (#20). Alles optional – nur Check-in und Check-out gehören
 * zusammen. Zeiten als HH:mm; ohne Uhrzeit gilt der Beginn des Tages.
 */
/** Ein Tag im Hafenplan einer Kreuzfahrt; ohne `placeName` ein Seetag. Zeiten als „HH:mm(:ss)“. */
export interface PortCallDto {
  date: string;
  placeName: string | null;
  latitude: number | null;
  longitude: number | null;
  arrivalTime: string | null;
  departureTime: string | null;
}

export interface StayDetailsDto {
  checkInDate: string | null;
  checkInTime: string | null;
  checkOutDate: string | null;
  checkOutTime: string | null;
  address: string | null;
  bookingReference: string | null;
  contactName: string | null;
  contactPhone: string | null;
  contactEmail: string | null;
  /** Hafenplan einer Kreuzfahrt (je Tag Hafen oder Seetag); leer oder fehlend bei gewöhnlichen Unterkünften. */
  portCalls?: PortCallDto[];
}

/** Unterbringung beim Anlegen/Ersetzen; ganz leer oder weggelassen = keine Angaben. */
export type StayDetailsInput = Partial<Record<keyof StayDetailsDto, StayDetailsDto[keyof StayDetailsDto]>>;

/**
 * Unterkunfts-Option (#19). Preise stehen in der erfassten Währung (`pricePerNight`, `priceTotal`) und –
 * mit dem erfassten Kurs umgerechnet – in der Reiserwährung (`*InTripCurrency`); ohne Preis alles null.
 */
export interface AccommodationOptionDto {
  id: string;
  tripId: string;
  name: string;
  placeName: string | null;
  latitude: number | null;
  longitude: number | null;
  link: string | null;
  amount: number | null;
  priceUnit: PriceUnit | null;
  nights: number | null;
  currency: string | null;
  exchangeRate: number | null;
  tripCurrency: string;
  pricePerNight: number | null;
  priceTotal: number | null;
  pricePerNightInTripCurrency: number | null;
  priceTotalInTripCurrency: number | null;
  freeCancellationUntil: string | null;
  cancellationTerms: string | null;
  board: Board | null;
  notes: string | null;
  /** Unterbringung (#20): Zeitraum, Adresse, Buchungsreferenz, Kontakt, Zahlungsfristen. */
  stay: StayDetailsDto;
  /** Gespeicherte Reihenfolge innerhalb der Reise, ab 1 (#20). */
  position: number;
  status: OptionStatus;
  createdAt: string;
}

/** Anlegen/Ersetzen einer Option (ersetzt alle Details). `exchangeRate` ist Pflicht bei Fremdwährung. */
export interface AccommodationOptionInput {
  name: string;
  placeName?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  link?: string | null;
  amount?: number | null;
  priceUnit?: PriceUnit | null;
  nights?: number | null;
  currency?: string | null;
  exchangeRate?: number | null;
  freeCancellationUntil?: string | null;
  cancellationTerms?: string | null;
  board?: Board | null;
  notes?: string | null;
  /** Unterbringung (#20); für „gebucht“ braucht es Check-in und Check-out im Reisezeitraum. */
  stay?: StayDetailsInput | null;
}
/** Verkehrsart einer Strecke (#21). */
export type TravelMode = 'CAR' | 'TRAIN' | 'FLIGHT' | 'FERRY' | 'OTHER';

/** Autostrecke: Mietwagen mit Buchung oder eigenes Auto ohne Buchung. */
export type CarKind = 'RENTAL' | 'OWN';

/**
 * Start oder Ziel einer Strecke: Adresse, Bahnhof oder Hafen (Name, Stadt) – oder ein Flughafen mit
 * IATA-Code. `resolved` ist true, wenn das Backend einen bekannten Code über das Flughafen-Verzeichnis
 * aufgelöst hat (Name, Stadt, Koordinaten); unbekannte Codes bleiben frei erfassbar.
 */
export interface RoutePlaceDto {
  code: string | null;
  name: string | null;
  city: string | null;
  latitude: number | null;
  longitude: number | null;
  resolved: boolean;
}

/** Kosten einer Strecke in der erfassten Währung und – mit Kurs – in der Reiserwährung. */
export interface RouteCostDto {
  amount: number;
  currency: string;
  exchangeRate: number;
  amountInTripCurrency: number;
}

/**
 * Strecke einer Reise (#21): Anreise, Abreise oder Weg unterwegs. Zeiten stehen als Ortszeit mit Zone
 * („2027-06-14T09:30:00+02:00“); `departureDay`/`arrivalDay` sind die Kalendertage am Abfahrts- und am
 * Ankunftsort (je Ortszeit).
 */
export interface RouteDto {
  id: string;
  mode: TravelMode;
  carKind: CarKind | null;
  from: RoutePlaceDto;
  to: RoutePlaceDto;
  departureAt: string;
  arrivalAt: string;
  departureDay: string;
  arrivalDay: string;
  number: string | null;
  bookingReference: string | null;
  seat: string | null;
  luggage: string | null;
  cost: RouteCostDto | null;
  link: string | null;
  notes: string | null;
  createdAt: string;
}

/**
 * Flugstatus je Flug mit Nummer (#159): eingetragene („planned“) und vom Anbieter erwartete Zeiten nebeneinander
 * (Ortszeit mit Zone). Die Zeiten der Strecke selbst bleiben unverändert. Fehlt eine erwartete Zeit, weiß der
 * Anbieter noch nichts (Flug liegt weiter als 48 h voraus).
 */
export interface FlightStatusDto {
  routeId: string;
  flight: string;
  state: string | null;
  cancelled: boolean;
  diverted: boolean;
  departed: boolean;
  arrived: boolean;
  plannedDeparture: string | null;
  expectedDeparture: string | null;
  plannedArrival: string | null;
  expectedArrival: string | null;
  departureDelayMinutes: number | null;
  arrivalDelayMinutes: number | null;
  departureGate: string | null;
  departureTerminal: string | null;
  arrivalTerminal: string | null;
  checkedAt: string;
}

export interface RoutePlaceInput {
  code?: string | null;
  name?: string | null;
  city?: string | null;
  latitude?: number | null;
  longitude?: number | null;
}

/**
 * Anlegen/Ersetzen einer Strecke (ersetzt alle Details). `exchangeRate` ist Pflicht bei Fremdwährung.
 * Ohne `code` braucht ein Ort einen Namen; bei FLIGHT brauchen Start und Ziel jeweils einen Code (3 Buchstaben).
 */
export interface RouteInput {
  mode: TravelMode;
  carKind?: CarKind | null;
  from: RoutePlaceInput;
  to: RoutePlaceInput;
  departureAt: string;
  arrivalAt: string;
  number?: string | null;
  bookingReference?: string | null;
  seat?: string | null;
  luggage?: string | null;
  amount?: number | null;
  currency?: string | null;
  exchangeRate?: number | null;
  link?: string | null;
  notes?: string | null;
}

/** Eintrag des Flughafen-Verzeichnisses (OurAirports, eingebaut). */
export interface AirportDto {
  iata: string;
  name: string;
  city: string | null;
  country: string | null;
  latitude: number;
  longitude: number;
}

export type ActivityCategory = 'EXCURSION' | 'SIGHTSEEING' | 'TOUR' | 'FOOD' | 'CULTURE' | 'NATURE' | 'SPORT' | 'OTHER';
export type BookingStatus = 'OPEN' | 'BOOKED' | 'PAID';

/**
 * Aktivität an einem Reisetag (#23). Ohne `startTime` ist sie eine Idee ohne feste Uhrzeit. Die Liste liefert der
 * Backend je Tag in Tagesplan-Reihenfolge: mit Uhrzeit nach der Uhrzeit, Ideen danach in `position`-Folge.
 * Kosten stehen in der erfassten Währung (`amount`) und umgerechnet in der Reiserwährung (`amountInTripCurrency`).
 */
/** Ein Stopp einer Tour in Reihenfolge; Uhrzeit „HH:MM:SS“ oder leer, Koordinaten optional. */
export interface TourStopDto {
  name: string;
  latitude: number | null;
  longitude: number | null;
  time: string | null;
  note: string | null;
}
/** Tour (Kategorie TOUR): Stopps in Reihenfolge und ein optionaler Endpunkt. Der Startpunkt ist der Ort der Aktivität. */
export interface TourDto {
  endPlaceName: string | null;
  endLatitude: number | null;
  endLongitude: number | null;
  stops: TourStopDto[];
}

export interface ActivityDto {
  id: string;
  tripId: string;
  date: string;
  startTime: string | null;
  title: string;
  category: ActivityCategory;
  placeName: string | null;
  latitude: number | null;
  longitude: number | null;
  amount: number | null;
  currency: string | null;
  exchangeRate: number | null;
  tripCurrency: string;
  amountInTripCurrency: number | null;
  bookingStatus: BookingStatus;
  link: string | null;
  notes: string | null;
  position: number;
  createdAt: string;
  /** Nur bei Kategorie TOUR gesetzt; ältere Antworten ohne Feld gelten als keine Tour. */
  tour?: TourDto | null;
}

/** Anlegen/Ersetzen einer Aktivität (ersetzt alle Details). Ohne Währung zählen Kosten in Reiserwährung. */
export interface ActivityInput {
  date: string;
  startTime?: string | null;
  title: string;
  category?: ActivityCategory | null;
  placeName?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  amount?: number | null;
  currency?: string | null;
  exchangeRate?: number | null;
  bookingStatus?: BookingStatus | null;
  link?: string | null;
  notes?: string | null;
  tour?: TourDto | null;
}
// Kosten je Buchung (#26): Beträge je Position in ihrer Währung, alle Summen in Reiserwährung
export type CostCategory = 'ACCOMMODATION' | 'TRANSPORT' | 'ACTIVITY' | 'OTHER';
export type ReferenceType = 'ACCOMMODATION' | 'ROUTE' | 'ACTIVITY';
export interface PaymentDto { id: string; date: string; amount: number; paidOn: string | null; paidBy: string | null }
// Kosten verteilen (#27): gleichmäßig oder mit Anteilen je Teilnehmer; die Anteile stehen an der Position
export type SplitMode = 'EQUAL' | 'SHARES';
export interface ShareDto { userId: string; weight: number }
export interface CostItemDto {
  id: string; tripId: string; position: number; category: CostCategory; title: string;
  referenceType: ReferenceType | null; referenceId: string | null;
  estimate: number | null; actual: number | null; currency: string; exchangeRate: number; bookedBy: string | null;
  estimateInTripCurrency: number; actualInTripCurrency: number | null; totalInTripCurrency: number;
  paidInTripCurrency: number; openInTripCurrency: number;
  nextDueDate: string | null; nextDueAmountInTripCurrency: number | null;
  payments: PaymentDto[];
  splitMode: SplitMode; shares: ShareDto[];
}
export interface TotalsDto { estimated: number; booked: number; total: number; paid: number; open: number }
export interface CategoryTotalsDto extends TotalsDto { category: CostCategory }
export interface BudgetDto { items: CostItemDto[]; total: TotalsDto; categories: CategoryTotalsDto[] }
/** Wer trägt was (#27): Soll, gezahlt, offen und Differenz je Person in Reiserwährung; die Sparwerte sind Vorschläge. */
export interface CostSplitPersonDto {
  userId: string; share: number; paid: number; open: number; difference: number;
  savingsTarget: number; savingsRate: number | null; savingsDeadline: string | null;
}
export interface TransferDto { from: string; to: string; amount: number }
export interface CostSplitDto { currency: string; today: string; persons: CostSplitPersonDto[]; transfers: TransferDto[] }
export interface PaymentInput { id?: string; date: string; amount: number; paidOn?: string | null; paidBy?: string | null }
export interface CostItemInput {
  category: CostCategory; title: string; referenceType?: ReferenceType | null; referenceId?: string | null;
  estimate?: number | null; actual?: number | null; currency?: string | null; exchangeRate?: number | null;
  bookedBy?: string | null; payments?: PaymentInput[];
  /** Verteilung (#27): fehlt sie, ist die Position gleichmäßig – die Position wird als Ganzes ersetzt. */
  splitMode?: SplitMode | null; shares?: ShareDto[] | null;
}

export interface InvitationDto { token: string; role: Role; expiresAt: string }

// Fristenliste (#22): Termine aus Unterkunft, Strecken und Kostenpositionen, nach Datum sortiert
export type DeadlineKind =
  | 'BUDGET_PAYMENT'
  | 'ACCOMMODATION_CANCELLATION'
  | 'ACCOMMODATION_CHECKIN'
  | 'ROUTE_BOARDING';
export type DeadlineStatus = 'OPEN' | 'DONE' | 'MISSED';
/**
 * Eine Frist. Führt das Fachmodul den Termin selbst (z. B. Bezahltag einer Zahlung), ist `doneBySource` wahr
 * und das Häkchen zeigt nur an – nehmen lässt es sich dann nicht.
 */
export interface DeadlineDto {
  tripId: string;
  kind: DeadlineKind;
  referenceId: string;
  title: string;
  dueOn: string;
  /** Betrag in Reiserwährung; null bei Terminen ohne Geld (Check-in, Boarding). */
  amountInTripCurrency: number | null;
  status: DeadlineStatus;
  doneOn: string | null;
  doneBySource: boolean;
}
/** Fristenliste einer Reise: `today` ist der Bezugstag des Servers (Rechenzeit), danach richten sich die Stände. */
export interface DeadlinesDto {
  today: string;
  /** Erinnerungs-Abstände in Tagen vor der Frist, absteigend. */
  reminderDays: number[];
  deadlines: DeadlineDto[];
}
/** Fristen aller Reisen des Nutzers; jede Frist trägt ihre `tripId`. */
/** Die Fristen einer Reise in der Übersicht; `editable` = OWNER oder EDITOR dort. */
export interface TripDeadlinesDto {
  tripId: string;
  editable: boolean;
  deadlines: DeadlineDto[];
}

export interface DeadlineOverviewDto {
  today: string;
  /** Nach Reise gebündelt, die Reise mit der frühesten offenen Frist zuerst. */
  trips: TripDeadlinesDto[];
}

// Restaurants in der Nähe einer Unterkunft (#24): Quelle OpenStreetMap, nur vom Backend abgefragt und dort einen
// Tag zwischengespeichert. „loading“ heißt, die Liste wird erst geholt – nach `retryAfterSeconds` erneut fragen.
export type RestaurantStatus = 'loading' | 'ready';
export interface RestaurantItemDto {
  id: string; // OpenStreetMap-Objekt, z. B. „node/123456“
  name: string;
  kind: 'RESTAURANT' | 'FAST_FOOD' | 'CAFE' | 'SUPERMARKET' | 'CONVENIENCE';
  kindLabel: string;
  cuisines: string[]; // OpenStreetMap-Codes, z. B. „italian“
  cuisineLabel: string | null;
  distanceM: number; // Luftlinie von der Unterkunft
  openingHours: string | null; // OpenStreetMap-Syntax, unverändert
  openNow: boolean | null; // null: lässt sich nicht auswerten
  mapUrl: string;
  latitude: number;
  longitude: number;
  address: string | null;
  website?: string | null; // nur http(s); für Speisekarten (#116)
  diets?: string[];
  wheelchair?: string | null;
  /** Deutscher, englischer oder umschriebener Name aus OSM bei fremder Schrift (z. B. Japanisch). */
  readableName?: string | null;
}
export interface RestaurantDto {
  status: RestaurantStatus;
  /** Stand älter als ein Tag, weil der Dienst nicht antwortet – die Liste bleibt trotzdem sichtbar. */
  stale: boolean;
  refreshing: boolean;
  latitude: number;
  longitude: number;
  radiusM: number;
  fetchedAt: string | null;
  zone: string | null;
  localTime: string | null;
  /** Treffer im Umkreis, unabhängig vom Küche- und Offen-Filter. */
  total: number;
  items: RestaurantItemDto[];
  /** Herkunft und Lizenz – muss überall sichtbar sein, wo die Liste erscheint (ODbL). */
  source: { id: string; name: string; attribution: string; license: string; url: string };
  retryAfterSeconds: number | null;
  hint: string | null;
}

// Orte für Aktivitäten im Umkreis (#109): gleicher Ablauf wie bei den Restaurants (OpenStreetMap, im Backend einen
// Tag zwischengespeichert, „loading“ beim ersten Abruf).
export interface SightItemDto {
  id: string; // OpenStreetMap-Objekt, z. B. „node/123456“
  name: string;
  category: string; // z. B. „museum“, „viewpoint“, „worship“
  categoryLabel: string;
  indoor: boolean | null; // null: gemischt oder unbekannt
  distanceM: number;
  openingHours: string | null;
  openNow: boolean | null;
  free: boolean | null; // true: kostenlos (fee=no)
  wheelchair: string | null; // „yes“, „limited“, „no“
  known: boolean; // hat einen Wikidata-Eintrag
  languages?: number | null; // in wie vielen Wikipedia-Sprachen es einen Artikel gibt
  wikidata: string | null;
  website: string | null;
  mapUrl: string;
  latitude: number;
  longitude: number;
  address: string | null;
  /** Deutscher, englischer oder umschriebener Name aus OSM bei fremder Schrift (z. B. Japanisch). */
  readableName?: string | null;
}
export interface SightDto {
  status: RestaurantStatus;
  stale: boolean;
  refreshing: boolean;
  latitude: number;
  longitude: number;
  radiusM: number;
  fetchedAt: string | null;
  zone: string | null;
  localTime: string | null;
  total: number;
  /** Kategorien, die es im Umkreis gibt, mit Anzahl – unabhängig von den Filtern. */
  categories: { code: string; label: string; count: number }[];
  items: SightItemDto[];
  source: { id: string; name: string; attribution: string; license: string; url: string };
  retryAfterSeconds: number | null;
  hint: string | null;
}

/** Wikipedia-Auszug zu einem Ort (#117); `languages`: in wie vielen Wikipedia-Sprachen es einen Artikel gibt. */
/** Eine Transferart mit geschätzter Dauer (#212). Preise gibt es nur mit genannter Quelle, derzeit keine. */
export interface TransferOptionDto {
  mode: 'WALK' | 'TAXI' | 'TRANSIT';
  minutes: number;
  meters: number;
  note: string;
  mapsUrl: string;
}

/** Eine Fahrt ohne Umstieg (#17), Zeiten als Ortszeit ohne Zone. `leaveAt`/`arriveAt` enthalten den Fußweg zur Unterkunft. */
export interface DirectRideDto {
  mode: 'BUS' | 'TRAM' | 'METRO' | 'RAIL' | 'FERRY' | 'OTHER';
  line: string;
  headsign: string;
  leaveAt: string;
  boardStop: string;
  boardAt: string;
  alightStop: string;
  alightAt: string;
  arriveAt: string;
  walkMinutes: number;
}

/** Direktfahrten zwischen Ankunftsort und Unterkunft (#17). `comparedDay`: Fahrplan des Reisetags fehlt, Fahrten von diesem Tag. */
export interface DirectRidesDto {
  status: 'OK' | 'NONE_IN_WINDOW' | 'NO_LINE' | 'UNAVAILABLE';
  windowStart: string;
  windowEnd: string;
  comparedDay: string | null;
  fetchedAt: string;
  rides: DirectRideDto[];
}

/** Straßenroute einer Autofahrt (#78), Fahrzeit ohne Verkehr und Pausen. `LINE`: nur Luftlinie, ohne Fahrzeit. */
export interface DrivingRouteDto {
  meters: number;
  minutes: number | null;
  source: 'OSRM' | 'VALHALLA' | 'LINE';
  line: { lat: number; lon: number }[];
}

/** Kurzbeschreibung eines Orts ohne Wikidata-Eintrag (#213). `source` sagt, woher der Text kommt. */
export interface PlaceDescriptionDto {
  text: string;
  source: 'wikipedia' | 'wikivoyage' | 'tags';
  language: string;
  url: string | null;
  license: string | null;
}
export interface WikiSummaryDto {
  wikidata: string;
  title: string;
  extract: string;
  language: string;
  url: string;
  languages: number;
  license: string;
}

/** Reise-Briefing eines Landes (#118): feste Länderdaten und ausgewählte Wikivoyage-Abschnitte. */
export interface CountryFactsDto {
  code: string;
  plugs: string[];
  voltage: string;
  frequency: string;
  general: string | null;
  police: string;
  ambulance: string;
  fire: string;
  tipping: 'NONE' | 'INCLUDED' | 'ROUND' | 'USUAL' | 'EXPECTED';
  tippingNote: string;
}
export interface BriefingDto {
  countryCode: string;
  countryName: string;
  currency: string | null;
  currencyName: string | null;
  facts: CountryFactsDto | null;
  sections: { title: string; text: string }[];
  wikivoyage: { title: string; language: string; url: string; license: string } | null;
  hint: string | null;
  /** Verhaltensregeln, nachts per Sprachmodell zusammengefasst (#113); fehlt ohne Sprachmodell. */
  rules?: { status: NightStatus; items: string[]; sourceUrl: string | null } | null;
}

/** „Jetzt auswerten“ (#46). */
export interface NightRunStateDto {
  available: boolean;
  startedAt: string | null;
}

/** Buchung importieren (#114): ein Auftrag und was daraus wurde. */
export type BookingImportStatus = 'QUEUED' | 'IN_PROGRESS' | 'DONE' | 'NEEDS_REVIEW' | 'FAILED';
export interface BookingItemDto {
  kind: 'ROUTE' | 'STAY' | 'ACTIVITY';
  id: string;
  summary: string;
}
export interface BookingImportDto {
  id: string;
  status: BookingImportStatus;
  tripId: string | null;
  fileName: string | null;
  source: 'TEXT' | 'PDF' | 'SCAN' | null;
  message: string | null;
  items: BookingItemDto[];
  createdAt: string;
  finishedAt: string | null;
  /** Was erkannt wurde, z. B. „2 Flüge“, und wie viele Angaben anzusehen sind (nur bei NEEDS_REVIEW). */
  recognized?: string | null;
  hints?: number;
  /** Gescheitert, aber der gelesene Text ist gespeichert: „Nochmal versuchen“ geht ohne neues Hochladen (#190). */
  retryable?: boolean;
}
type Nullable<T> = { [K in keyof T]: T[K] | null };
type Leg = Nullable<{ number: string; from: string; to: string; departureDate: string; departureTime: string; arrivalDate: string; arrivalTime: string }>;
/** Die erkannte Buchung; beim Eintragen kommt sie geprüft und korrigiert zurück. */
export interface BookingDraftDto {
  flights: Leg[];
  journeys: (Leg & { mode: 'TRAIN' | 'FERRY' | 'BUS' })[];
  stay: Nullable<{ name: string; address: string; checkInDate: string; checkInTime: string; checkOutDate: string; checkOutTime: string;
    phone: string; email: string }> | null;
  tickets: Nullable<{ title: string; place: string; date: string; time: string }>[];
  car: Nullable<{ company: string; pickupPlace: string; pickupDate: string; pickupTime: string; returnPlace: string; returnDate: string;
    returnTime: string }> | null;
  reference: string | null;
  totalAmount: number | null;
  totalCurrency: string | null;
}
/** Angabe zum Ansehen, z. B. „flights.0.arrivalDate“; ohne `field` gilt der Hinweis für den ganzen Beleg. */
export interface DraftHintDto { field: string; message: string }
export interface BookingDraftViewDto {
  id: string;
  fileName: string | null;
  source: 'TEXT' | 'PDF' | 'SCAN' | null;
  tripId: string | null;
  text: string | null;
  draft: BookingDraftDto;
  hints: DraftHintDto[];
  /** Ortsnamen zu Flughafen-Codes. */
  airports: Record<string, string>;
}
/** Eintrag aus einem Import, der noch „zu prüfen“ ist. */
export interface BookingReviewDto {
  kind: 'ROUTE' | 'STAY';
  itemId: string;
  importId: string;
  source: 'TEXT' | 'PDF' | 'SCAN';
  summary: string;
  createdAt: string;
}

/** Stand eines Nachtauftrags für das Sprachmodell (#108). OFF: kein Sprachmodell eingerichtet. */
export type NightStatus = 'QUEUED' | 'OK' | 'EMPTY' | 'OFF';
export type SightTrait = 'romantisch' | 'regentag' | 'ruhig' | 'lokal' | 'familie' | 'aussicht';
/** Steckbrief eines Orts (#112): weiche Merkmale, Dauer, Beschreibung nur mit Wikipedia-Quelle. */
export interface SightProfileDto {
  id: string;
  status: NightStatus;
  description: string | null;
  traits: SightTrait[];
  duration: string | null;
  sourceUrl: string | null;
  /** Aus der englischen Wikipedia übersetzt; sonst Wortlaut der deutschen. */
  translated?: boolean;
}
export interface SightProfileRequest {
  id: string;
  name: string;
  category: string;
  wikidata: string | null;
}
/** Packvorschläge (#115): Lage der Reise rein, Vorschläge mit Grund raus. */
export interface PackingSuggestionRequest {
  destination: string;
  month: string;
  nights: number | null;
  climate: string;
  activities: string[];
  existing: string[];
}
export interface PackingSuggestionsDto {
  key: string;
  status: NightStatus;
  suggestions: { item: string; reason: string }[];
}

/** Was über die Speisekarte eines Restaurants bekannt ist (#116). Preise in Ortswährung. */
export type MenuStatus = 'QUEUED' | 'OK' | 'NO_MENU' | 'NO_PRICES' | 'BLOCKED' | 'ERROR';
export interface MenuInfoDto {
  id: string;
  status: MenuStatus;
  menuUrl: string | null;
  currency: string | null;
  priceTypical: number | null; // oberes Viertel der Preise ≈ typisches Hauptgericht
  priceLevel: number | null; // 1–4 (€–€€€€)
  priceCount: number | null;
  checkedAt: string | null;
  /** Gerichte nach Rubrik mit deutschem Namen (#111, nachts per Sprachmodell); leer, solange nicht eingeordnet. */
  items?: MenuItemDto[];
}
export interface MenuItemDto {
  original: string; // Name, wie er auf der Karte steht
  german: string; // maschinell übersetzt und geprüft; leer, wenn es keine sichere Übersetzung gibt
  section: 'Vorspeise' | 'Hauptgericht' | 'Beilage' | 'Dessert' | 'Getraenk';
  price: number;
  currency: string;
}
export interface MenuRequest {
  id: string;
  website: string;
  latitude: number;
  longitude: number;
}

/** Ein Reisetag mit Vorhersage (#25); fehlende Einzelwerte sind null. */
export interface ForecastDayDto {
  date: string;
  code: number;
  maxTempC: number | null;
  minTempC: number | null;
  precipitationMm: number | null;
  rainChance: number | null;
  windSpeedKmh: number | null;
  /** Morgens (6–11), mittags (11–17), abends (17–22 Uhr) in Ortszeit (#128); leer ohne Stundenwerte. */
  parts?: ForecastPartDto[];
}

export interface ForecastPartDto {
  part: 'MORNING' | 'MIDDAY' | 'EVENING';
  tempC: number | null;
  code: number | null;
  rainChance: number | null;
}

/**
 * Schätzung je Tag aus Vorjahren (#130) – keine Vorhersage. `rainShare` und `parts[].rainChance` sind Anteile der
 * Stichproben mit Regen (derselbe Tag ±3 Tage der letzten Jahre), keine Wahrscheinlichkeiten.
 */
export interface EstimateDayDto {
  date: string;
  code: number | null;
  maxTempC: number | null;
  minTempC: number | null;
  rainShare: number | null;
  samples: number;
  parts?: ForecastPartDto[];
}
export interface EstimatesDto {
  latitude: number;
  longitude: number;
  years: number;
  fetchedAt: string;
  days: EstimateDayDto[];
}

/** Tagesvorhersage für einen Zeitraum (#25). Tage ohne Vorhersage fehlen in `days`. */
export interface DailyForecastDto {
  status: 'ready';
  stale: boolean;
  latitude: number;
  longitude: number;
  timezone: string | null;
  /** Abrufzeitpunkt der Daten (ISO). */
  fetchedAt: string;
  /** Letzter Tag, für den es eine Vorhersage gibt; dahinter liefert Open-Meteo nichts. */
  horizonEnd: string | null;
  days: ForecastDayDto[];
  /** Warum nur ein alter Stand zu sehen ist (bei `stale`), sonst null. */
  hint: string | null;
}

/** Klimatische Mittelwerte (#25): dieselben Tage der letzten Jahre, gemittelt. */
export interface ClimateDto {
  latitude: number;
  longitude: number;
  start: string;
  end: string;
  /** Zahl der Jahre, die in die Mittelwerte eingegangen sind. */
  years: number;
  totalDays: number;
  avgMaxC: number | null;
  avgMinC: number | null;
  rainyDays: number | null;
  fetchedAt: string;
}

const t = (id: string) => `/api/v1/trips/${id}`;

/** Öffentlicher Anwendungsschlüssel für Web Push (#28), base64url. */
export interface PushKeyDto {
  publicKey: string;
}
/** Ein angemeldetes Gerät (#28): der Endpunkt identifiziert es beim Push-Dienst, die Kennung nennt den Browser. */
export interface PushSubscriptionDto {
  endpoint: string;
  userAgent: string | null;
  createdAt: string;
  lastSuccessAt: string | null;
}
/** Anmeldung eines Geräts, wie der Browser sie liefert. */
export interface PushSubscriptionInput {
  endpoint: string;
  keys: { p256dh: string; auth: string };
  userAgent: string;
}
/** Ergebnis der Testnachricht: zugestellt bzw. fehlgeschlagen, gezählt je Gerät. */
export interface PushTestDto {
  sent: number;
  failed: number;
}
/** Push je Reise und Teilnehmer (#28); fehlt der Eintrag, ist er an. */
export interface NotificationSettingsDto {
  enabled: boolean;
}

/** Art eines eigenen Eintrags: genommener Urlaubstag oder Tag, an dem Urlaub nicht möglich ist. */
export type LeaveKind = 'LEAVE' | 'BLOCKED';
/** Urlaubskontingent eines Jahres: Kontingent, Arbeitstage (1 = Montag … 7 = Sonntag) und Feiertagsregion. */
export interface LeaveSettingsDto {
  year: number;
  allowanceDays: number;
  workingDays: number[];
  subdivision: string | null;
}
export interface LeaveEntryDto {
  id: string;
  date: string;
  kind: LeaveKind;
  note: string | null;
}
/** Eine Reise mit festem Zeitraum und die Urlaubstage, die sie im Jahr kostet. */
export interface LeavePlannedTripDto {
  tripId: string;
  title: string;
  startDate: string;
  endDate: string;
  leaveDays: number;
}
export interface LeaveSummaryDto {
  allowanceDays: number;
  fromTrips: number;
  ownEntries: number;
  plannedTotal: number;
  remaining: number;
}
/**
 * Urlaubstage eines Jahres (#33). Ohne gespeicherte Einstellungen gilt das Standardkontingent (30 Tage,
 * Montag bis Freitag, bundesweite Feiertage) und `note` weist darauf hin. Fällt der Feiertagsdienst aus, steht
 * `holidaysAvailable` auf false – gerechnet wird dann nur mit Wochenenden.
 */
export interface YearLeaveDto {
  year: number;
  settings: LeaveSettingsDto;
  settingsConfigured: boolean;
  trips: LeavePlannedTripDto[];
  entries: LeaveEntryDto[];
  summary: LeaveSummaryDto;
  holidaysAvailable: boolean;
  note: string | null;
}
/** Ein empfohlener Block: Zeitraum, Preis in Urlaubstagen, freie Tage insgesamt und was sie frei macht. */
export interface LeaveProposalDto {
  startDate: string;
  endDate: string;
  leaveDays: number;
  freeDays: number;
  /** Auf zwei Nachkommastellen gerundet. */
  freeDaysPerLeaveDay: number;
  /** Feiertage, die auf einen Arbeitstag fallen und damit einen Urlaubstag sparen. */
  holidaysUsed: number;
  holidays: HolidayDto[];
  bridgeDays: string[];
  /** Urlaubstage je Jahr (Schlüssel = Jahr), wenn der Block über den Jahreswechsel reicht. */
  leaveDaysByYear: Record<string, number>;
}
/** Empfehlung (#33): Rangliste bei einem Block, Aufteilung bei mehreren; `note` erklärt Einschränkungen. */
export interface LeaveRecommendationDto {
  year: number;
  /** Verplant wurden so viele Urlaubstage wie möglich, höchstens `daysRequested`. */
  daysRequested: number;
  blocksRequested: number;
  holidaysAvailable: boolean;
  note: string | null;
  proposals: LeaveProposalDto[];
}
/** Urlaubstage eines möglichen Zeitraums einer Reise; `cheapest` kennzeichnet den sparsamsten. */
export interface PeriodLeaveCostDto {
  periodId: string;
  startDate: string;
  endDate: string;
  leaveDays: number;
  preferred: boolean;
  cheapest: boolean;
}
/** Was eine Reise an Urlaubstagen kostet – gerechnet mit den Einstellungen des Betrachters (#33). */
export interface TripLeaveCostDto {
  tripId: string;
  title: string;
  periods: PeriodLeaveCostDto[];
  /** Urlaubstage des festen Zeitraums; null bei Ideen und Reisen ohne Datum. */
  fixedLeaveDays: number | null;
  workingDays: number[];
  subdivision: string | null;
}
export interface LeaveSettingsInput {
  allowanceDays: number;
  workingDays: number[];
  subdivision?: string | null;
}

export const api = {
  me: () => request<MeDto>('/api/v1/me'),
  /** Ohne Anmeldung und ohne Offline-Cache: Einstellungen für Fehlerberichte (ADR-0027). */
  clientConfig: async () => {
    if (config.mock) return null;
    const res = await fetch(`${config.apiBaseUrl}/api/v1/client-config`);
    return res.ok ? (await res.json()) as { sentryDsn: string | null; environment: string | null; release: string | null } : null;
  },

  listTrips: () => request<TripDto[]>('/api/v1/trips'),
  getTrip: (id: string) => request<TripDto>(t(id)),
  createTrip: (body: TripInput) => request<TripDto>('/api/v1/trips', json('POST', body)),
  updateTrip: (id: string, body: TripUpdateInput) => request<TripDto>(t(id), json('PUT', body)),
  /** Statuswechsel nach dem Statusmodell; ungültige Wechsel lehnt das Backend mit 422 ab. */
  // periodId (#18): beim Reservieren wahlweise einer der gesammelten Zeiträume – er wird der reservierte
  changeTripStatus: (id: string, status: TripStatus, periodId?: string) =>
    request<TripDto>(`${t(id)}/status`, json('POST', periodId ? { status, periodId } : { status })),
  deleteTrip: (id: string) => request<void>(t(id), json('DELETE')),

  // Mögliche Zeiträume (#17): nur bei Ideen und reservierten Reisen; alle drei liefern die Reise zurück.
  addPeriod: (id: string, body: { startDate: string; endDate: string; preferred: boolean }) =>
    request<TripDto>(`${t(id)}/periods`, json('POST', body)),
  setPeriodPreferred: (id: string, periodId: string, preferred: boolean) =>
    request<TripDto>(`${t(id)}/periods/${periodId}`, json('PUT', { preferred })),
  removePeriod: (id: string, periodId: string) => request<void>(`${t(id)}/periods/${periodId}`, json('DELETE')),

  /**
   * Gesetzliche Feiertage im Zeitraum (ISO-Daten), aufsteigend. Ohne Bundesland nur die bundesweiten.
   * Fällt der Dienst aus, wirft der Aufruf – der Kalender bleibt dann ohne Feiertage nutzbar (#17).
   */
  listHolidays: (from: string, to: string, subdivision?: string) => {
    const q = new URLSearchParams({ from, to, ...(subdivision ? { subdivision } : {}) });
    return request<HolidayDto[]>(`/api/v1/holidays?${q}`);
  },

  /**
   * Tageskurs der EZB als Vorschlag (#110). Unbekannte Währung: 422; EZB aus und kein früherer Stand: 503.
   * Ein von Hand eingetragener Kurs geht immer vor – die Ansichten übernehmen den Vorschlag nur auf Tipp.
   */
  exchangeRate: (from: string, to: string) =>
    request<ExchangeRateDto>(`/api/v1/exchange-rates?${new URLSearchParams({ from, to })}`),

  /**
   * Restaurants, Imbisse und Cafés um einen Punkt (#24). Ist der Dienst aus und gibt es keinen gespeicherten Stand,
   * wirft der Aufruf (503) – der Rest der Reise bleibt nutzbar. `query` kommt aus lib/restaurants.ts.
   */
  findRestaurants: (query: string) => request<RestaurantDto>(query),
  /** Supermärkte und Läden im Umkreis (#219); `query` kommt aus lib/restaurants.ts (shopQuery). */
  findShops: (query: string) => request<RestaurantDto>(query),
  /** Speisekarten (#116): bekannte Auswertungen zu Restaurants (OSM-Kennungen). */
  menus: (ids: string[]) =>
    request<MenuInfoDto[]>(`/api/v1/menus?${new URLSearchParams(ids.map((id) => ['id', id]))}`),
  /** Ein Restaurant für die nächste Nacht vormerken. */
  requestMenu: (req: MenuRequest) => request<void>('/api/v1/menus', json('POST', req)),
  /** Die nächsten Restaurants einer Liste automatisch vormerken (höchstens 15). */
  menusNearest: (reqs: MenuRequest[]) => request<void>('/api/v1/menus/nearest', json('POST', reqs)),
  /** Orte für Aktivitäten im Umkreis (#109); `query` kommt aus lib/sights.ts. 503 wie bei den Restaurants. */
  findSights: (query: string) => request<SightDto>(query),
  bookingImports: () => request<BookingImportDto[]>('/api/v1/booking-imports'),
  bookingDraft: (importId: string) => request<BookingDraftViewDto>(`/api/v1/booking-imports/${importId}/draft`),
  enterBookingImport: (importId: string, tripId: string, draft: BookingDraftDto) =>
    request<BookingImportDto>(`/api/v1/booking-imports/${importId}/enter`, json('POST', { tripId, draft })),
  discardBookingImport: (importId: string) => request<void>(`/api/v1/booking-imports/${importId}`, { method: 'DELETE' }),
  retryBookingImport: (importId: string) =>
    request<BookingImportDto>(`/api/v1/booking-imports/${importId}/retry`, { method: 'POST' }),
  bookingReviews: (tripId: string) => request<BookingReviewDto[]>(`${t(tripId)}/booking-reviews`),
  confirmBookingReview: (tripId: string, kind: string, itemId: string) =>
    request<void>(`${t(tripId)}/booking-reviews/${kind}/${itemId}`, { method: 'DELETE' }),
  nightRunState: () => request<NightRunStateDto>('/api/v1/night-runs'),
  startNightRun: () => request<NightRunStateDto>('/api/v1/night-runs', { method: 'POST' }),
  sightProfiles: (ids: string[]) =>
    request<SightProfileDto[]>(`/api/v1/sight-profiles?${new URLSearchParams(ids.map((id) => ['id', id]))}`),
  requestSightProfiles: (reqs: SightProfileRequest[]) => request<void>('/api/v1/sight-profiles', json('POST', reqs)),
  packingSuggestions: (req: PackingSuggestionRequest) =>
    request<PackingSuggestionsDto>('/api/v1/packing-suggestions', json('POST', req)),

  /** Reise-Briefing für einen Ort (#118); `undefined`, wenn der Punkt in keinem Land liegt (204). */
  briefing: (lat: number, lon: number) =>
    request<BriefingDto | undefined>(`/api/v1/briefing?${new URLSearchParams({ lat: String(lat), lon: String(lon) })}`),
  /** Wikipedia-Auszug zu einem Ort (#117); `undefined`, wenn es keinen deutschen oder englischen Artikel gibt (204). */
  /** Kurzbeschreibung für Orte ohne Wikipedia-Eintrag (#213): Wikipedia, Wikivoyage oder ein Satz aus den Tags. */
  placeDescription: (params: { name: string; wikidata?: string | null; category?: string; city?: string | null }) => {
    const q = new URLSearchParams({ name: params.name });
    if (params.wikidata) q.set('wikidata', params.wikidata);
    if (params.category) q.set('category', params.category);
    if (params.city) q.set('city', params.city);
    return request<PlaceDescriptionDto>(`/api/v1/place-descriptions?${q}`);
  },
  wikiSummary: (wikidata: string) =>
    request<WikiSummaryDto | undefined>(`/api/v1/wiki-summary?${new URLSearchParams({ wikidata })}`),

  /**
   * Tagesvorhersage für einen Zeitraum (#25), vom Backend bei Open-Meteo geholt und 15 Minuten wiederverwendet;
   * `refresh` erzwingt einen neuen Abruf. Ist der Dienst aus und gibt es keinen gespeicherten Stand, wirft der Aufruf (503).
   */
  dailyForecast: (lat: number, lon: number, start: string, end: string, refresh = false) => {
    const q = new URLSearchParams({ lat: String(lat), lon: String(lon), start, end, ...(refresh ? { refresh: 'true' } : {}) });
    return request<DailyForecastDto>(`/api/v1/weather/daily?${q}`);
  },

  /** Schätzung je Tag aus Vorjahren für Tage ohne Vorhersage (#130); höchstens 62 Tage. */
  weatherEstimate: (lat: number, lon: number, start: string, end: string) =>
    request<EstimatesDto>(`/api/v1/weather/estimate?${new URLSearchParams({ lat: String(lat), lon: String(lon), start, end })}`),

  /** Klimatische Mittelwerte für dieselben Tage der letzten Jahre (#25); Zeitraum höchstens 21 Tage. */
  climate: (lat: number, lon: number, start: string, end: string) => {
    const q = new URLSearchParams({ lat: String(lat), lon: String(lon), start, end });
    return request<ClimateDto>(`/api/v1/weather/climate?${q}`);
  },

  listParticipants: (tripId: string) => request<ParticipantDto[]>(`${t(tripId)}/participants`),
  changeRole: (tripId: string, userId: string, role: 'EDITOR' | 'VIEWER') =>
    request<ParticipantDto>(`${t(tripId)}/participants/${userId}`, json('PUT', { role })),
  removeParticipant: (tripId: string, userId: string) =>
    request<void>(`${t(tripId)}/participants/${userId}`, json('DELETE')),
  createInvitation: (tripId: string, role: 'EDITOR' | 'VIEWER') =>
    request<InvitationDto>(`${t(tripId)}/invitations`, json('POST', { role })),
  listInvitations: (tripId: string) => request<InvitationDto[]>(`${t(tripId)}/invitations`),
  revokeInvitation: (tripId: string, token: string) =>
    request<void>(`${t(tripId)}/invitations/${encodeURIComponent(token)}`, json('DELETE')),
  acceptInvitation: (token: string) =>
    request<{ tripId: string }>(`/api/v1/invitations/${encodeURIComponent(token)}/accept`, json('POST')),

  listExpenses: (tripId: string) => request<ExpenseDto[]>(`${t(tripId)}/expenses`),
  addExpense: (
    tripId: string,
    body: { amount: number; description?: string; payerId?: string; participants: string[] },
  ) => request<ExpenseDto>(`${t(tripId)}/expenses`, json('POST', body)),
  removeExpense: (tripId: string, expenseId: string) =>
    request<void>(`${t(tripId)}/expenses/${expenseId}`, json('DELETE')),
  balances: (tripId: string) => request<BalanceDto[]>(`${t(tripId)}/expenses/balances`),
  settlements: (tripId: string) => request<SettlementDto[]>(`${t(tripId)}/expenses/settlements`),

  /** „Erledigt“ in der Heute-Ansicht (#222, Teil 2): gilt für alle Reisenden gemeinsam. */
  doneActivities: (tripId: string) => request<string[]>(`${t(tripId)}/done-activities`),
  setActivityDone: (tripId: string, activityId: string, done: boolean) =>
    request<void>(`${t(tripId)}/done-activities/${activityId}`, { method: done ? 'PUT' : 'DELETE' }),
  /** Erinnerungen an Ausflüge und Touren der eigenen Person (Schalter, Vorlauf, Uhrzeit). */
  reminderSettings: () => request<ReminderSettings>('/api/v1/reminder-settings'),
  saveReminderSettings: (body: ReminderSettings) =>
    request<ReminderSettings>('/api/v1/reminder-settings', json('PUT', body)),
  listPacking: (tripId: string) => request<PackingItemDto[]>(`${t(tripId)}/packing`),
  addPacking: (tripId: string, text: string) =>
    request<PackingItemDto>(`${t(tripId)}/packing`, json('POST', { text })),
  togglePacking: (tripId: string, itemId: string) =>
    request<PackingItemDto>(`${t(tripId)}/packing/${itemId}/toggle`, json('POST')),
  removePacking: (tripId: string, itemId: string) =>
    request<void>(`${t(tripId)}/packing/${itemId}`, json('DELETE')),
  /** Hängt eine eigene Vorlage an die Packliste (#50): liefert nur die Einträge, die neu dazugekommen sind. */
  attachPackingTemplate: (tripId: string, templateId: string) =>
    request<PackingItemDto[]>(`${t(tripId)}/packing/templates/${templateId}`, json('POST')),
  /** Packliste teilen (#211): nur der Organisator legt Links an, listet sie und widerruft sie. */
  /** Der Token kommt vom Gerät, damit der Link auch offline angelegt werden kann (wird beim Senden übertragen). */
  createPackingShareLink: (tripId: string, token: string) =>
    request<CreatedPackingShareLinkDto>(`${t(tripId)}/packing/share-links`, json('POST', { token })),
  listPackingShareLinks: (tripId: string) =>
    request<PackingShareLinkDto[]>(`${t(tripId)}/packing/share-links`),
  revokePackingShareLink: (tripId: string, linkId: string) =>
    request<void>(`${t(tripId)}/packing/share-links/${linkId}`, json('DELETE')),
  /** Packliste über einen geteilten Link: lesen, abhaken, hinzufügen, löschen. */
  sharedPacking: (token: string) => request<PackingItemDto[]>(`/api/v1/packing/shared/${token}`),
  addSharedPacking: (token: string, text: string) =>
    request<PackingItemDto>(`/api/v1/packing/shared/${token}`, json('POST', { text })),
  toggleSharedPacking: (token: string, itemId: string) =>
    request<PackingItemDto>(`/api/v1/packing/shared/${token}/${itemId}/toggle`, json('POST')),
  removeSharedPacking: (token: string, itemId: string) =>
    request<void>(`/api/v1/packing/shared/${token}/${itemId}`, json('DELETE')),
  /** Macht aus der Packliste der Reise eine neue Vorlage (#50). */
  derivePackingTemplate: (tripId: string, name: string) =>
    request<PackingTemplateDto>(`${t(tripId)}/packing/templates`, json('POST', { name })),

  // Packlisten-Vorlagen (#50): immer nur die eigenen – lesen, anlegen, umbenennen, löschen
  listPackingTemplates: () => request<PackingTemplateDto[]>('/api/v1/packing/templates'),
  createPackingTemplate: (name: string) =>
    request<PackingTemplateDto>('/api/v1/packing/templates', json('POST', { name })),
  renamePackingTemplate: (templateId: string, name: string) =>
    request<PackingTemplateDto>(`/api/v1/packing/templates/${templateId}`, json('PUT', { name })),
  removePackingTemplate: (templateId: string) =>
    request<void>(`/api/v1/packing/templates/${templateId}`, json('DELETE')),
  addPackingTemplateItem: (templateId: string, text: string) =>
    request<PackingTemplateItemDto>(`/api/v1/packing/templates/${templateId}/items`, json('POST', { text })),
  renamePackingTemplateItem: (templateId: string, itemId: string, text: string) =>
    request<PackingTemplateItemDto>(`/api/v1/packing/templates/${templateId}/items/${itemId}`, json('PUT', { text })),
  removePackingTemplateItem: (templateId: string, itemId: string) =>
    request<void>(`/api/v1/packing/templates/${templateId}/items/${itemId}`, json('DELETE')),
  /** Speichert die Reihenfolge aller Einträge der Vorlage: die IDs in der gewünschten Folge. */
  orderPackingTemplateItems: (templateId: string, itemIds: string[]) =>
    request<PackingTemplateItemDto[]>(`/api/v1/packing/templates/${templateId}/items/order`, json('PUT', { itemIds })),
  getPackingTemplateSettings: () =>
    request<PackingTemplateSettingsDto>('/api/v1/packing/templates/settings'),
  updatePackingTemplateSettings: (templateIds: string[]) =>
    request<PackingTemplateSettingsDto>('/api/v1/packing/templates/settings', json('PUT', { defaultTemplateIds: templateIds })),

  // Unterkunfts-Optionen (#19): lesen = alle Teilnehmer, ändern = OWNER/EDITOR
  /** Transferoptionen Ankunftsort → Unterkunft (#212): Schätzung aus den Koordinaten, ohne Preise. */
  transferOptions: (fromLat: number, fromLon: number, toLat: number, toLon: number) =>
    request<TransferOptionDto[]>(`/api/v1/transfers?${new URLSearchParams({ fromLat: String(fromLat), fromLon: String(fromLon), toLat: String(toLat), toLon: String(toLon) })}`),
  /** Fahrten ohne Umstieg (#17): `at` als Ortszeit – frühester Einstieg oder mit `arriveBy` späteste Ankunft; `airport`: Flughafen statt Bahnhof. */
  directRides: (from: { lat: number; lon: number }, to: { lat: number; lon: number }, at: string, arriveBy: boolean, airport: boolean) =>
    request<DirectRidesDto>(`/api/v1/transfers/direct?${new URLSearchParams({ fromLat: String(from.lat), fromLon: String(from.lon), toLat: String(to.lat), toLon: String(to.lon), at: `${at.slice(0, 16)}:00`, arriveBy: String(arriveBy), airport: String(airport) })}`),
  /** Straßenroute zwischen zwei Orten mit dem Auto (#78). */
  drivingRoute: (from: { lat: number; lon: number }, to: { lat: number; lon: number }) =>
    request<DrivingRouteDto>(`/api/v1/driving-route?${new URLSearchParams({ fromLat: String(from.lat), fromLon: String(from.lon), toLat: String(to.lat), toLon: String(to.lon) })}`),
  listAccommodation: (tripId: string) => request<AccommodationOptionDto[]>(`${t(tripId)}/accommodation-options`),
  addAccommodation: (tripId: string, body: AccommodationOptionInput) =>
    request<AccommodationOptionDto>(`${t(tripId)}/accommodation-options`, json('POST', body)),
  updateAccommodation: (tripId: string, optionId: string, body: AccommodationOptionInput) =>
    request<AccommodationOptionDto>(`${t(tripId)}/accommodation-options/${optionId}`, json('PUT', body)),
  setAccommodationStatus: (tripId: string, optionId: string, status: OptionStatus) =>
    request<AccommodationOptionDto>(`${t(tripId)}/accommodation-options/${optionId}/status`, json('POST', { status })),
  removeAccommodation: (tripId: string, optionId: string) =>
    request<void>(`${t(tripId)}/accommodation-options/${optionId}`, json('DELETE')),
  /** Speichert die Reihenfolge aller Optionen der Reise (#20): die IDs in der gewünschten Reihenfolge. */
  reorderAccommodation: (tripId: string, optionIds: string[]) =>
    request<void>(`${t(tripId)}/accommodation-options/order`, json('PUT', { optionIds })),

  // Strecken (#21): lesen = alle Teilnehmer, ändern = OWNER/EDITOR; `on` filtert auf einen Abfahrtstag
  listRoutes: (tripId: string, on?: string) =>
    request<RouteDto[]>(`${t(tripId)}/routes${on ? `?on=${encodeURIComponent(on)}` : ''}`),
  /** Flugstatus (#159): Verspätung, Ausfall, Umleitung – leer ohne Flüge oder ohne Anbieter-Schlüssel. */
  flightStatus: (tripId: string) => request<FlightStatusDto[]>(`${t(tripId)}/flight-status`),
  addRoute: (tripId: string, body: RouteInput) => request<RouteDto>(`${t(tripId)}/routes`, json('POST', body)),
  updateRoute: (tripId: string, routeId: string, body: RouteInput) =>
    request<RouteDto>(`${t(tripId)}/routes/${routeId}`, json('PUT', body)),
  removeRoute: (tripId: string, routeId: string) => request<void>(`${t(tripId)}/routes/${routeId}`, json('DELETE')),
  /** Flughafen-Verzeichnis: löst einen IATA-Code auf; unbekannte Codes meldet das Backend mit 404. */
  findAirport: (code: string) => request<AirportDto>(`/api/v1/airports/${encodeURIComponent(code)}`),

  // Aktivitäten je Reisetag (#23): lesen = alle Teilnehmer, ändern = OWNER/EDITOR
  listActivities: (tripId: string) => request<ActivityDto[]>(`${t(tripId)}/activities`),
  /** Deutsche Übersetzung oder Umschrift eines fremdsprachigen Ortsnamens; ohne Treffer ein leeres Objekt. */
  translatePlaceName: (name: string) =>
    request<{ translation?: string }>(`/api/v1/place-names/translation?name=${encodeURIComponent(name)}`),
  addActivity: (tripId: string, body: ActivityInput) =>
    request<ActivityDto>(`${t(tripId)}/activities`, json('POST', body)),
  updateActivity: (tripId: string, activityId: string, body: ActivityInput) =>
    request<ActivityDto>(`${t(tripId)}/activities/${activityId}`, json('PUT', body)),
  /** Speichert die Reihenfolge eines Tages: `ids` sind alle Aktivitäten dieses Tages in der gewünschten Folge. */
  orderActivities: (tripId: string, date: string, ids: string[]) =>
    request<ActivityDto[]>(`${t(tripId)}/activities/order`, json('PUT', { date, ids })),
  removeActivity: (tripId: string, activityId: string) =>
    request<void>(`${t(tripId)}/activities/${activityId}`, json('DELETE')),

  // Kosten je Buchung (#26): lesen = alle Teilnehmer, ändern = OWNER/EDITOR
  getBudget: (tripId: string) => request<BudgetDto>(`${t(tripId)}/budget`),
  addCostItem: (tripId: string, body: CostItemInput) =>
    request<CostItemDto>(`${t(tripId)}/budget/items`, json('POST', body)),
  replaceCostItem: (tripId: string, itemId: string, body: CostItemInput) =>
    request<CostItemDto>(`${t(tripId)}/budget/items/${itemId}`, json('PUT', body)),
  removeCostItem: (tripId: string, itemId: string) =>
    request<void>(`${t(tripId)}/budget/items/${itemId}`, json('DELETE')),
  /** Kosten verteilen (#27): lesen = alle Teilnehmer. */
  getCostSplit: (tripId: string) => request<CostSplitDto>(`${t(tripId)}/cost-split`),
  // Fristenliste (#22): lesen = alle Teilnehmer, Häkchen und Erinnerungs-Abstände = OWNER/EDITOR
  listDeadlines: (tripId: string) => request<DeadlinesDto>(`${t(tripId)}/deadlines`),
  listAllDeadlines: () => request<DeadlineOverviewDto>('/api/v1/deadlines'),
  /** Häkchen setzen (`done`) oder nehmen; jede Änderung liefert die neue Liste der Reise. */
  setDeadlineDone: (tripId: string, kind: string, referenceId: string, done: boolean) =>
    request<DeadlinesDto>(`${t(tripId)}/deadlines/${encodeURIComponent(kind)}/${encodeURIComponent(referenceId)}`, json('PUT', { done })),
  updateReminderDays: (tripId: string, daysBefore: number[]) =>
    request<DeadlinesDto>(`${t(tripId)}/deadlines/settings`, json('PUT', { daysBefore })),
  // Web Push (#28): Schlüssel ist öffentlich, alles andere bezieht sich auf den angemeldeten Nutzer
  pushKey: () => request<PushKeyDto>('/api/v1/push/key'),
  listPushDevices: () => request<PushSubscriptionDto[]>('/api/v1/push/subscriptions'),
  registerPushDevice: (body: PushSubscriptionInput) =>
    request<PushSubscriptionDto>('/api/v1/push/subscriptions', json('PUT', body)),
  removePushDevice: (endpoint: string) =>
    request<void>('/api/v1/push/subscriptions', json('DELETE', { endpoint })),
  sendTestPush: () => request<PushTestDto>('/api/v1/push/test', { method: 'POST' }),
  /** Push für eine Reise an- oder ausschalten; gilt für alle Teilnehmer, auch „Nur ansehen“. */
  getNotificationSettings: (tripId: string) => request<NotificationSettingsDto>(`${t(tripId)}/notifications/settings`),
  updateNotificationSettings: (tripId: string, enabled: boolean) =>
    request<NotificationSettingsDto>(`${t(tripId)}/notifications/settings`, json('PUT', { enabled })),

  // Urlaubstage (#33): Kontingent und Verplanung sieht nur die Person selbst
  leaveYear: (year: number) => request<YearLeaveDto>(`/api/v1/leave/years/${year}`),
  saveLeaveSettings: (year: number, body: LeaveSettingsInput) =>
    request<LeaveSettingsDto>(`/api/v1/leave/years/${year}/settings`, json('PUT', body)),
  listLeaveEntries: (year: number) => request<LeaveEntryDto[]>(`/api/v1/leave/years/${year}/entries`),
  addLeaveEntry: (body: { date: string; kind: LeaveKind; note?: string | null }) =>
    request<LeaveEntryDto>('/api/v1/leave/entries', json('POST', body)),
  removeLeaveEntry: (id: string) => request<void>(`/api/v1/leave/entries/${id}`, json('DELETE')),
  /**
   * Empfehlung (#33): ohne `days` das Restkontingent, ohne `blocks` ein Block. Liegen keine Feiertage vor,
   * rechnet das Backend nur mit Wochenenden – die Antwort sagt das in `note`.
   */
  recommendLeave: (year: number, days?: number, blocks?: number) => {
    const q = new URLSearchParams({
      ...(days !== undefined ? { days: String(days) } : {}),
      ...(blocks !== undefined ? { blocks: String(blocks) } : {}),
    });
    return request<LeaveRecommendationDto>(`/api/v1/leave/years/${year}/recommendations${q.size ? `?${q}` : ''}`);
  },
  /** Urlaubstage je möglichem Zeitraum einer Reise (#33); alle mit Blickrecht auf die Reise dürfen lesen. */
  tripLeaveCost: (tripId: string) => request<TripLeaveCostDto>(`/api/v1/leave/trips/${tripId}`),

  getSavings: (tripId: string) => request<SavingsPlanDto | undefined>(`${t(tripId)}/savings-plan`),
  upsertSavings: (tripId: string, body: { targetAmount: number; deadline: string }) =>
    request<SavingsPlanDto>(`${t(tripId)}/savings-plan`, json('POST', body)),
  recordSavings: (planId: string, amount: number) =>
    request<SavingsPlanDto>(`/api/v1/savings-plans/${planId}/records`, json('POST', { amount })),
};
