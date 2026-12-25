import type { BookingDraftDto, DraftHintDto } from '../api/client';
import { formatDate, formatMoney } from './format';

// Prüfansicht (Buchung importieren): die erkannte Buchung als Schritte mit Feldern, damit Oberfläche und Tests
// dieselben Regeln nutzen. Jede Angabe hat einen Schlüssel wie im Hinweis des Servers, z. B. „flights.0.arrivalTime“.

export type EntryKind = 'FLIGHT' | 'JOURNEY' | 'STAY' | 'TICKET' | 'CAR';
export type FieldType = 'text' | 'date' | 'time' | 'mode' | 'code' | 'amount' | 'currency';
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
  fields: [f('totalAmount', 'Preis', 'amount'), f('totalCurrency', 'Währung', 'currency')] }];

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
  if (row.fields[0].key === 'totalAmount') {
    const amount = amountOf(values.totalAmount ?? '');
    const currency = (values.totalCurrency ?? '').trim().toUpperCase();
    return amount && currency ? formatMoney(amount, currency) : `${values.totalAmount ?? ''} ${currency}`.trim();
  }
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

/** Wie Belege die Monate nennen: deutsch, englisch, französisch, spanisch, italienisch, portugiesisch. */
const MONTHS = ['januar|jänner|january|jan|janvier|enero|gennaio|janeiro', 'februar|feber|february|feb|février|fevrier|febrero|febbraio|fevereiro',
  'märz|maerz|march|mär|mar|mrz|mars|marzo|março', 'april|apr|avril|abril|aprile', 'mai|may|mayo|maggio|maio', 'juni|june|jun|juin|junio|giugno|junho',
  'juli|july|jul|juillet|julio|luglio|julho', 'august|aug|août|aout|agosto', 'september|sept|sep|septembre|septiembre|settembre|setembro',
  'oktober|october|okt|oct|octobre|octubre|ottobre|outubro', 'november|nov|novembre|noviembre|novembro',
  'dezember|december|dez|dec|décembre|decembre|diciembre|dicembre|dezembro'];
const esc = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const GAP = '[\\s,;|·•]*';
const CURRENCY = '(?:€|£|¥|\\$|[A-Z]{3}(?!\\p{L}))';

/** Suchmuster einer Angabe, das genaueste zuerst; das nächste zählt nur, wenn der Beleg das davor nicht enthält. */
function searches(type: FieldType, value: string, place: string): RegExp[] {
  const v = value.trim();
  if (type === 'time') {
    const [h, m] = v.split(':').map(Number);
    if (!v || Number.isNaN(h) || Number.isNaN(m)) return [];
    const mm = String(m).padStart(2, '0');
    const twelve = `0?${h % 12 || 12}`;
    const forms = [`${twelve}[:.]${mm}\\s*${h < 12 ? 'a' : 'p'}\\.?m\\.?`, `0?${h}(?:[:.]|\\s?h\\s?)${mm}(?![\\d:])`];
    // „ab 14 Uhr“, „14 h“, „2 pm“; „2 am“ mit Leerzeichen könnte auch „am Strand“ meinen
    if (m === 0) forms.push(`0?${h}\\s*(?:Uhr|h)(?![\\p{L}\\d])`, `${twelve}${h < 12 ? '(?:am|\\s?a\\.m\\.)' : '\\s?(?:pm|p\\.m\\.)'}(?!\\p{L})`);
    return [new RegExp(`(?<![\\d:.,])(?:${forms.join('|')})`, 'giu'), new RegExp(`(?<![\\d.,])${String(h).padStart(2, '0')}${mm}(?!\\d)`, 'gu')];
  }
  if (type === 'date') {
    const [y, m, d] = v.split('-').map(Number);
    if (!y || !m || !d) return [];
    const year = `(?:${y}|'?${String(y).slice(2)}(?![\\d:.]))`;
    const month = `(?:${MONTHS[m - 1]})(?!\\p{L})\\.?`;
    return [new RegExp(`(?<!\\d)(?:${y}[-/.]0?${m}[-/.]0?${d}(?!\\d)|0?${d}[./-]0?${m}[./-](?:${y}|${String(y).slice(2)})?(?!\\d)|0?${m}/0?${d}/${year}(?!\\d)`
      + `|0?${d}(?:\\.|er|º|°|st|nd|rd|th)?[\\s-]*(?:de\\s+)?${month}(?:[\\s-]*(?:del?\\s+)?${year})?)`
      + `|(?<!\\p{L})${month}\\s+0?${d}(?:st|nd|rd|th)?(?![\\d:])(?:,?\\s+${y})?`, 'giu')];
  }
  if (type === 'amount') {
    const n = amountOf(v);
    if (!n) return [];
    const [whole, cents] = n.toFixed(2).split('.');
    const digits = `(?<![\\d.,])${whole.replace(/\B(?=(\d{3})+$)/g, "[.,'’\\s]?")}`;
    const end = '(?!\\d|[.,]\\d)';
    if (cents !== '00') return [new RegExp(`(?:${CURRENCY}\\s?)?${digits}[.,]${cents}${end}(?:\\s?${CURRENCY})?`, 'gu')];
    const round = `${digits}(?:[.,](?:00|-{1,2}|–))?${end}`;
    return [new RegExp(`${CURRENCY}\\s?${round}|${round}\\s?(?:${CURRENCY}|Euro)`, 'gu'), new RegExp(round, 'gu')];
  }
  if (type === 'mode' || type === 'currency' || v.length < 2) return [];
  if (type === 'code') {
    return [new RegExp(`(?<![A-Za-z])${esc(v.toUpperCase())}(?![A-Za-z])`, 'gu'), ...(place ? searches('text', place, '') : [])];
  }
  const words = v.split(/\s+/).map(esc).join('\\s+').replace(/([A-Z\d])\\s\+(?=\d)/g, '$1\\s*');
  // So vergleicht auch der Server: Zeilenumbrüche, Kommas und die Art der Striche und Anführungszeichen zählen nicht
  const loose = [...v.replace(/[\s,;|·•]+/g, '')].map((c) => (/[-\u2010-\u2015\u2212]/.test(c) ? '[-\\u2010-\\u2015\\u2212]'
    : /['’‘`´]/.test(c) ? "['’‘`´]" : /["“”„«»]/.test(c) ? '["“”„«»]' : esc(c))).join(GAP);
  return [new RegExp(`(?<![\\p{L}\\d])${words}(?![\\p{L}\\d])`, 'giu'), new RegExp(loose, 'giu')];
}

/** Muster, mit dem eine Angabe im Beleg zu finden ist; `null`, wenn sie dort nicht steht. */
export const patternOf = (type: FieldType, value: string, text: string, place = ''): RegExp | null =>
  searches(type, value, place).find((re) => text.search(re) >= 0) ?? null;

export interface Piece { text: string; mark: 'none' | 'shared' | 'known' | 'active' }

/** Den Beleg in Stücke teilen: Angaben des Eintrags und der ganzen Buchung markiert, die gewählte Zeile hervorgehoben. */
export function markText(text: string, known: RegExp[], active: RegExp[], shared: RegExp[] = []): Piece[] {
  const spans: { from: number; to: number; mark: Exclude<Piece['mark'], 'none'> }[] = [];
  const collect = (list: RegExp[], mark: Exclude<Piece['mark'], 'none'>) => {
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
  collect(shared, 'shared');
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
