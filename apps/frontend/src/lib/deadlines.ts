// Fristenliste (#22): Bezeichnungen, Zeitangaben und Gruppierung der Fristen, die das Backend aus Unterkunft,
// Strecken und geplanten Kosten einsammelt. Alle Zeitangaben rechnen mit dem Bezugstag der Liste (`today`,
// Rechenzeit des Servers), nicht mit der Uhr des Geräts – sonst stünden „heute“ und der Status im Widerspruch.
import type { DeadlineDto } from '../api/client';
import { formatDate, formatNearDate, parseIsoDate } from './format';

/** Die Arten, die die Fachmodule melden; unbekannte Arten zeigt die Liste mit ihrem Code. */
export type DeadlineKind =
  | 'BUDGET_PAYMENT'
  | 'ACCOMMODATION_CANCELLATION'
  | 'ACCOMMODATION_CHECKIN'
  | 'ROUTE_BOARDING';

/** Was zu tun ist – der Titel einer Frist nennt nur ihre Quelle („Hotel Colombo“, „Flüge Porto“). */
export const KIND_LABELS: Record<DeadlineKind, string> = {
  BUDGET_PAYMENT: 'Zahlung',
  ACCOMMODATION_CANCELLATION: 'Kostenlos stornieren bis',
  ACCOMMODATION_CHECKIN: 'Check-in',
  ROUTE_BOARDING: 'Boarding',
};

export function kindLabel(kind: string): string {
  return (KIND_LABELS as Record<string, string>)[kind] ?? kind;
}

/** Der Bereich der Reise, in dem die Quelle einer Frist liegt – dorthin führt ein Antippen der Zeile. */
export function targetTab(kind: string): 'trip-costs' | 'trip-accommodation' | 'trip-routes' {
  if (kind === 'BUDGET_PAYMENT') return 'trip-costs';
  if (kind === 'ROUTE_BOARDING') return 'trip-routes';
  return 'trip-accommodation';
}

/** Link in einen Bereich der Reise. Zahlungen stehen bei den Kosten unter „Geplant“, auch während der Reise. */
export function sectionLink(section: ReturnType<typeof targetTab>, tripId: string) {
  return { name: section, params: { id: tripId }, ...(section === 'trip-costs' ? { query: { ansicht: 'geplant' } } : {}) };
}

/** Tage von `today` bis `dueOn` (negativ = vorbei) – ISO-Tage ohne UTC-Verschiebung. */
export function dayDiff(today: string, dueOn: string): number {
  return Math.round((parseIsoDate(dueOn).getTime() - parseIsoDate(today).getTime()) / 86_400_000);
}

/** „heute“, „morgen“, „in 3 Tagen“, „vor 2 Tagen“ – bezogen auf den Bezugstag der Liste. */
export function relativeDayLabel(dueOn: string, today: string): string {
  const d = dayDiff(today, dueOn);
  if (d === 0) return 'heute';
  if (d === 1) return 'morgen';
  if (d === 2) return 'übermorgen';
  if (d > 1) return `in ${d} Tagen`;
  if (d === -1) return 'gestern';
  return `vor ${-d} Tagen`;
}

/** Zahlungen sind zu erledigen; alles andere sind Termine, die von selbst vorbeigehen. */
export const isPayment = (d: DeadlineDto): boolean => d.kind === 'BUDGET_PAYMENT';
/** Rot ist nur, was wirklich noch zu tun ist: eine offene Zahlung nach ihrem Tag. */
export const isOverdue = (d: DeadlineDto): boolean => d.status === 'MISSED' && isPayment(d);

export interface DeadlineGroups {
  /** Was ansteht, nach Datum; überfällige Zahlungen stehen damit oben. Vergangene Flüge, Check-ins und Stornofristen fehlen. */
  open: DeadlineDto[];
  /** Bezahlt oder abgehakt. */
  done: DeadlineDto[];
}

/** Gleiche Tage nach Art und Titel, damit die Reihenfolge fest ist. */
export const byDueDate = (a: DeadlineDto, b: DeadlineDto): number =>
  a.dueOn.localeCompare(b.dueOn) || a.kind.localeCompare(b.kind) || a.title.localeCompare(b.title);

export function groupDeadlines(list: readonly DeadlineDto[]): DeadlineGroups {
  return {
    open: list.filter((d) => d.status === 'OPEN' || isOverdue(d)).sort(byDueDate),
    done: list.filter((d) => d.status === 'DONE').sort(byDueDate),
  };
}

/** So nah nennt die Zeile neben dem Datum auch „in 20 Tagen“. */
const NEAR_DAYS = 30;
const capital = (text: string) => text[0].toUpperCase() + text.slice(1);
/** Zusammengehöriges bricht am Handy nicht auseinander („in / 20 Tagen“). */
const glue = (text: string) => text.replace(/ /g, '\u00a0');

/** Titel einer Zeile. Über alle Reisen steht darunter der Name der Reise, der Check-in nennt sich deshalb selbst. */
export const deadlineTitle = (d: DeadlineDto, tripTitle?: string): string =>
  (tripTitle && d.kind === 'ACCOMMODATION_CHECKIN' ? `Check-in ${d.title}` : d.title).replace(/\([^)]*\)/g, glue);

/**
 * Zweite Zeile: über alle Reisen „Portugal 2027, in 20 Tagen“, in einer Reise statt des Namens, worum es geht.
 * Überfälliges beginnt mit „Vor 4 Tagen fällig“, Erledigtes nennt den Tag.
 */
export function deadlineNote(d: DeadlineDto, today: string, tripTitle?: string): string {
  if (d.status === 'DONE') {
    const verb = isPayment(d) && d.doneBySource ? 'Bezahlt' : 'Erledigt';
    return [d.doneOn ? `${verb} am ${glue(formatNearDate(d.doneOn, today))}` : verb, tripTitle].filter(Boolean).join(', ');
  }
  const when = glue(relativeDayLabel(d.dueOn, today));
  if (isOverdue(d)) return [`${capital(when)} fällig`, tripTitle].filter(Boolean).join(', ');
  const cancellation = d.kind === 'ACCOMMODATION_CANCELLATION';
  const what = tripTitle ? (cancellation ? 'Stornofrist' : '') : cancellation ? 'Letzter Tag, kostenlos zu stornieren' : kindLabel(d.kind);
  return [what, tripTitle, dayDiff(today, d.dueOn) <= NEAR_DAYS ? when : ''].filter(Boolean).join(', ');
}

/** Datumsspalte: Tag groß, Monat klein; das Jahr nur, wenn es fast ein Jahr oder länger hin ist. */
export function dateParts(iso: string, today: string): { day: string; month: string; year: string } {
  const [day, month] = formatDate(iso).split(/\.\s+/); // „13. Jan.“; der Monat allein hieße „Jan“
  return { day, month, year: Math.abs(dayDiff(today, iso)) > 330 ? iso.slice(0, 4) : '' };
}

/** Erinnerungs-Abstände als Satz: [7, 2] → „7 und 2 Tage vorher“, [1] → „1 Tag vorher“. */
export function reminderLabel(days: readonly number[]): string {
  if (days.length === 0) return 'ohne Vorlauf';
  if (days.length === 1) return days[0] === 1 ? '1 Tag vorher' : `${days[0]} Tage vorher`;
  return `${days.slice(0, -1).join(', ')} und ${days[days.length - 1]} Tage vorher`;
}

/** Zur Auswahl angebotene Abstände (Tage vor der Frist); das Backend nimmt höchstens MAX_REMINDER_DAYS. */
export const REMINDER_CHOICES: readonly number[] = [14, 7, 5, 3, 2, 1];
export const MAX_REMINDER_DAYS = 5;
export const DEFAULT_REMINDER_DAYS: readonly number[] = [7, 2];

/** Prüft eine Auswahl wie das Backend; leer, wenn sie in Ordnung ist. */
export function reminderChoiceError(days: readonly number[]): string | null {
  if (days.length === 0) return 'Mindestens ein Abstand ist nötig.';
  if (days.length > MAX_REMINDER_DAYS) return `Höchstens ${MAX_REMINDER_DAYS} Abstände sind möglich.`;
  return null;
}

/** Eindeutige Abstände, absteigend – so speichert das Backend sie. */
export function normalizeReminderDays(days: readonly number[]): number[] {
  return [...new Set(days)].sort((a, b) => b - a);
}
