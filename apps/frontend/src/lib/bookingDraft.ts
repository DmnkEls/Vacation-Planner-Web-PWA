import type { BookingDraftDto, DraftHintDto } from '../api/client';
import { formatDate } from './format';

// Prüfansicht (Buchung importieren): die erkannte Buchung als Schritte mit Feldern, damit Oberfläche und Tests
// dieselben Regeln nutzen. Jede Angabe hat einen Schlüssel wie im Hinweis des Servers, z. B. „flights.0.arrivalTime“.

export type EntryKind = 'FLIGHT' | 'JOURNEY' | 'STAY' | 'TICKET' | 'CAR';
export type FieldType = 'text' | 'date' | 'time' | 'mode' | 'code';
export interface Field { key: string; label: string; type: FieldType }
/** Eine Zeile der Ansicht; Datum und Uhrzeit stehen zusammen. */
export interface Row { label: string; fields: Field[] }
export interface Entry {
  kind: EntryKind;
  /** Schlüssel in den Hinweisen; `null`, wenn von Hand ergänzt. */
  path: string | null;
  values: Record<string, string>;
  /** So gelesen; leer bei Ergänztem. */
  read: Record<string, string>;
}

const f = (key: string, label: string, type: FieldType = 'text'): Field => ({ key, label, type });
const when = (label: string, date: string, time: string): Row => ({
  label, fields: [f(date, `${label} Datum`, 'date'), f(time, `${label} Uhrzeit`, 'time')],
});
const one = (label: string, key: string, type: FieldType = 'text'): Row => ({ label, fields: [f(key, label, type)] });

export const ROWS: Record<EntryKind, Row[]> = {
  FLIGHT: [one('Von', 'from', 'code'), one('Nach', 'to', 'code'), when('Abflug', 'departureDate', 'departureTime'),
    when('Ankunft', 'arrivalDate', 'arrivalTime'), one('Flug', 'number')],
  JOURNEY: [one('Art', 'mode', 'mode'), one('Von', 'from'), one('Nach', 'to'), when('Abfahrt', 'departureDate', 'departureTime'),
    when('Ankunft', 'arrivalDate', 'arrivalTime'), one('Nummer', 'number')],
  STAY: [one('Name', 'name'), one('Adresse', 'address'), when('Anreise', 'checkInDate', 'checkInTime'),
    when('Abreise', 'checkOutDate', 'checkOutTime'), one('Telefon', 'phone'), one('E-Mail', 'email')],
  TICKET: [one('Titel', 'title'), one('Ort', 'place'), when('Termin', 'date', 'time')],
  CAR: [one('Anbieter', 'company'), one('Abholort', 'pickupPlace'), when('Abholung', 'pickupDate', 'pickupTime'),
    one('Rückgabeort', 'returnPlace'), when('Rückgabe', 'returnDate', 'returnTime')],
};
/** Angaben, die für die ganze Buchung gelten. */
export const SHARED_ROWS: Row[] = [one('Buchungs-Nr.', 'reference'), { label: 'Preis',
  fields: [f('totalAmount', 'Preis'), f('totalCurrency', 'Währung')] }];

export const KIND_NAMES: Record<EntryKind, [string, string]> = {
  FLIGHT: ['Flug', 'Flüge'], JOURNEY: ['Fahrt', 'Fahrten'], STAY: ['Unterkunft', 'Unterkünfte'],
  TICKET: ['Ticket', 'Tickets'], CAR: ['Mietwagen', 'Mietwagen'],
};
export const MODES: Record<string, string> = { TRAIN: 'Bahn', FERRY: 'Fähre', BUS: 'Bus' };

const keysOf = (kind: EntryKind) => ROWS[kind].flatMap((r) => r.fields);

function toValues(fields: Field[], source: object): Record<string, string> {
  const raw = source as Record<string, string | number | null | undefined>;
  return Object.fromEntries(fields.map((x) => {
    const v = raw[x.key];
    return [x.key, v == null ? '' : x.type === 'time' ? String(v).slice(0, 5) : String(v)];
  }));
}

function entry(kind: EntryKind, path: string, source: object): Entry {
  const read = toValues(keysOf(kind), source);
  return { kind, path, read, values: { ...read } };
}

export function toEntries(d: BookingDraftDto): Entry[] {
  return [
    ...(d.flights ?? []).map((x, i) => entry('FLIGHT', `flights.${i}`, x)),
    ...(d.journeys ?? []).map((x, i) => entry('JOURNEY', `journeys.${i}`, x)),
    ...(d.stay ? [entry('STAY', 'stay', d.stay)] : []),
    ...(d.tickets ?? []).map((x, i) => entry('TICKET', `tickets.${i}`, x)),
    ...(d.car ? [entry('CAR', 'car', d.car)] : []),
  ];
}

export const toShared = (d: BookingDraftDto): Record<string, string> => {
  const v = toValues(SHARED_ROWS.flatMap((r) => r.fields), d);
  const amount = d.totalAmount;
  return { ...v, totalAmount: amount == null ? '' : (Number.isInteger(amount) ? String(amount) : amount.toFixed(2)).replace('.', ',') };
};

export const emptyEntry = (kind: EntryKind): Entry => {
  const blank = toValues(keysOf(kind), kind === 'JOURNEY' ? { mode: 'TRAIN' } : {});
  return { kind, path: null, read: {}, values: blank };
};

/** Was sich noch ergänzen lässt: Unterkunft und Mietwagen gibt es je Beleg nur einmal. */
export const addable = (entries: Entry[]): EntryKind[] =>
  (Object.keys(ROWS) as EntryKind[]).filter((k) => !((k === 'STAY' || k === 'CAR') && entries.some((e) => e.kind === k)));

/** Betrag aus der Eingabe („1.234,50“ oder „1234.50“); leer ist `null`, Unlesbares `undefined`. */
export function amountOf(text: string): number | null | undefined {
  const t = text.replace(/\s/g, '');
  if (!t) return null;
  const n = Number(t.includes(',') ? t.replace(/\./g, '').replace(',', '.') : t);
  return Number.isFinite(n) && n >= 0 ? n : undefined;
}

export function toDraft(entries: Entry[], shared: Record<string, string>): BookingDraftDto {
  const amount = amountOf(shared.totalAmount ?? '');
  if (amount === undefined) throw new Error('Den Preis verstehe ich nicht. Bitte als Zahl eintragen, zum Beispiel 129,90.');
  const currency = (shared.totalCurrency ?? '').trim().toUpperCase();
  if (amount !== null && !/^[A-Z]{3}$/.test(currency)) throw new Error('Zum Preis fehlt die Währung, zum Beispiel EUR.');
  const of = (kind: EntryKind) => entries.filter((e) => e.kind === kind)
    .map((e) => Object.fromEntries(Object.entries(e.values).map(([k, v]) => [k, v.trim() || null])));
  return {
    flights: of('FLIGHT'), journeys: of('JOURNEY'), tickets: of('TICKET'), stay: of('STAY')[0] ?? null, car: of('CAR')[0] ?? null,
    reference: shared.reference?.trim() || null, totalAmount: amount, totalCurrency: amount === null ? null : currency,
  } as unknown as BookingDraftDto;
}

export const isChanged = (e: Entry, key: string) => e.path !== null && e.values[key] !== e.read[key];

/** Zahl der korrigierten Zeilen – Datum und Uhrzeit zusammen zählen als eine Angabe. */
export const changedCount = (e: Entry) => ROWS[e.kind].filter((r) => r.fields.some((x) => isChanged(e, x.key))).length;

/** Hinweise einer Zeile; was geändert wurde, braucht keinen mehr. */
export function rowHints(row: Row, path: string | null, hints: DraftHintDto[], changed: (key: string) => boolean): string[] {
  if (path === null) return [];
  if (row.fields.some((x) => changed(x.key))) return [];
  const prefix = path ? `${path}.` : '';
  return hints.filter((h) => row.fields.some((x) => h.field === prefix + x.key)).map((h) => h.message);
}

const longDate = (iso: string) => (/^\d{4}-\d{2}-\d{2}$/.test(iso) ? formatDate(iso, true) : iso);

/** Eine Zeile zum Lesen: „14. Mai 2027, 06:15“, „Düsseldorf (DUS)“. */
export function rowText(row: Row, values: Record<string, string>, airports: Record<string, string> = {}): string {
  if (row.fields[0].key === 'totalAmount') return values.totalAmount ? `${values.totalAmount} ${values.totalCurrency}`.trim() : '';
  return row.fields.map((x) => {
    const v = values[x.key] ?? '';
    if (x.type === 'date') return longDate(v);
    if (x.type === 'mode') return MODES[v] ?? v;
    if (x.type === 'code') return airports[v.toUpperCase()] ? `${airports[v.toUpperCase()]} (${v.toUpperCase()})` : v.toUpperCase();
    return v;
  }).filter(Boolean).join(', ');
}

/** Ein Eintrag für die Zusammenfassung: Titel und Zeile darunter. */
export function summaryOf(e: Entry): { title: string; line: string } {
  const v = e.values;
  const day = (iso: string) => (iso ? formatDate(iso) : 'Datum fehlt');
  const span = (a: string, b: string) => [a, b].filter(Boolean).join(' – ');
  switch (e.kind) {
    case 'FLIGHT':
    case 'JOURNEY': {
      const arrival = v.arrivalDate && v.arrivalDate !== v.departureDate ? `${day(v.arrivalDate)} ${v.arrivalTime}` : v.arrivalTime;
      const code = (s: string) => (e.kind === 'FLIGHT' ? s.toUpperCase() : s) || '?';
      return { title: `${code(v.from)} → ${code(v.to)}`,
        line: [`${day(v.departureDate)}, ${span(v.departureTime, arrival)}`, v.number || (e.kind === 'JOURNEY' ? MODES[v.mode] : '')].filter(Boolean).join(' · ') };
    }
    case 'STAY': return { title: v.name || 'Ohne Namen', line: `${day(v.checkInDate)} – ${day(v.checkOutDate)}` };
    case 'TICKET': return { title: v.title || 'Ohne Titel', line: [day(v.date), v.time].filter(Boolean).join(', ') };
    default: return { title: v.company ? `Mietwagen ${v.company}` : 'Mietwagen', line: `${day(v.pickupDate)} – ${day(v.returnDate)}` };
  }
}

const MONTHS: string[][] = [['Januar', 'January', 'Jan'], ['Februar', 'February', 'Feb'], ['März', 'March', 'Mär', 'Mar'], ['April', 'Apr'],
  ['Mai', 'May'], ['Juni', 'June', 'Jun'], ['Juli', 'July', 'Jul'], ['August', 'Aug'], ['September', 'Sept', 'Sep'],
  ['Oktober', 'October', 'Okt', 'Oct'], ['November', 'Nov'], ['Dezember', 'December', 'Dez', 'Dec']];
const esc = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** Muster, mit dem eine Angabe im Beleg zu finden ist; `null`, wenn es nichts zu suchen gibt. */
export function patternOf(type: FieldType, value: string): RegExp | null {
  const v = value.trim();
  if (v.length < 2 || type === 'mode') return null;
  if (type === 'time') {
    const [h, m] = v.split(':').map(Number);
    if (Number.isNaN(h) || Number.isNaN(m)) return null;
    const mm = String(m).padStart(2, '0');
    const half = `${h % 12 || 12}[:.]${mm}\\s*${h < 12 ? 'a' : 'p'}\\.?m\\.?`;
    return new RegExp(`(?<![\\d:.])(?:${half}|0?${h}[:.]${mm}(?![\\d:]))`, 'gi');
  }
  if (type === 'date') {
    const [y, m, d] = v.split('-').map(Number);
    if (!y || !m || !d) return null;
    const names = MONTHS[m - 1].map(esc).join('|');
    return new RegExp(`(?<!\\d)(?:${v}|0?${d}[./]0?${m}[./](?:${y}|${String(y).slice(2)})?(?!\\d)|0?${d}\\.?\\s+(?:${names})\\b\\.?(?:\\s+${y})?`
      + `|(?:${names})\\.?\\s+0?${d}(?:st|nd|rd|th)?(?!\\d)(?:,?\\s+${y})?)`, 'gi');
  }
  const body = v.split(/\s+/).map(esc).join('\\s+').replace(/([A-Z\d])\\s\+(?=\d)/g, '$1\\s*');
  return new RegExp(type === 'code' ? `(?<![A-Za-z])${body}(?![A-Za-z])` : body, type === 'code' ? 'g' : 'gi');
}

export interface Piece { text: string; mark: 'none' | 'known' | 'active' }

/** Den Beleg in Stücke teilen: erkannte Angaben des Eintrags markiert, die gewählte Zeile hervorgehoben. */
export function markText(text: string, known: RegExp[], active: RegExp[]): Piece[] {
  const spans: { from: number; to: number; mark: 'known' | 'active' }[] = [];
  const collect = (list: RegExp[], mark: 'known' | 'active') => {
    for (const re of list) {
      for (const m of text.matchAll(re)) {
        const from = m.index;
        const to = from + m[0].length;
        if (to > from && !spans.some((s) => from < s.to && to > s.from)) spans.push({ from, to, mark });
      }
    }
  };
  collect(active, 'active'); // zuerst: die gewählte Angabe gewinnt bei Überschneidung
  collect(known, 'known');
  spans.sort((a, b) => a.from - b.from);
  const out: Piece[] = [];
  let at = 0;
  for (const s of spans) {
    if (s.from > at) out.push({ text: text.slice(at, s.from), mark: 'none' });
    out.push({ text: text.slice(s.from, s.to), mark: s.mark });
    at = s.to;
  }
  if (at < text.length) out.push({ text: text.slice(at), mark: 'none' });
  return out;
}
