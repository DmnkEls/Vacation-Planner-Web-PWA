// Fristenliste (#22): Bezeichnungen, Zeitangaben und Gruppierung der Fristen, die das Backend aus Unterkunft,
// Strecken und geplanten Kosten einsammelt. Alle Zeitangaben rechnen mit dem Bezugstag der Liste (`today`,
// Rechenzeit des Servers), nicht mit der Uhr des Geräts – sonst stünden „heute“ und der Status im Widerspruch.
import type { DeadlineDto } from '../api/client';
import { parseIsoDate } from './format';

/** Die Arten, die die Fachmodule melden; unbekannte Arten zeigt die Liste mit ihrem Code. */
export type DeadlineKind =
  | 'BUDGET_PAYMENT'
  | 'ACCOMMODATION_CANCELLATION'
  | 'ACCOMMODATION_CHECKIN'
  | 'ROUTE_BOARDING';

/** Offen = noch zu erledigen; erledigt = Häkchen gesetzt oder vom Fachmodul selbst erledigt; verpasst = vorbei und offen. */
export type DeadlineStatus = 'OPEN' | 'DONE' | 'MISSED';

/** Was zu tun ist – der Titel einer Frist nennt nur ihre Quelle („Hotel Colombo“, „Flüge Porto“). */
export const KIND_LABELS: Record<DeadlineKind, string> = {
  BUDGET_PAYMENT: 'Zahlung',
  ACCOMMODATION_CANCELLATION: 'Kostenlos stornieren bis',
  ACCOMMODATION_CHECKIN: 'Check-in',
  ROUTE_BOARDING: 'Boarding',
};

export const STATUS_LABELS: Record<DeadlineStatus, string> = {
  OPEN: 'offen',
  DONE: 'erledigt',
  MISSED: 'verpasst',
};

export function kindLabel(kind: string): string {
  return (KIND_LABELS as Record<string, string>)[kind] ?? kind;
}

export function statusLabel(status: string): string {
  return (STATUS_LABELS as Record<string, string>)[status] ?? status;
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

export interface DeadlineGroups {
  /** Offen und heute oder später – das, was jetzt ansteht. */
  upcoming: DeadlineDto[];
  /** Vorbei und nicht erledigt – fällt auf. */
  missed: DeadlineDto[];
  /** Erledigt, mit Häkchen oder vom Fachmodul. */
  done: DeadlineDto[];
}

/** Fristen in drei Blöcke, jeden nach Datum; gleiche Tage nach Art und Titel, damit die Reihenfolge fest ist. */
export function groupDeadlines(list: readonly DeadlineDto[]): DeadlineGroups {
  const byDate = (a: DeadlineDto, b: DeadlineDto) =>
    a.dueOn.localeCompare(b.dueOn) || a.kind.localeCompare(b.kind) || a.title.localeCompare(b.title);
  return {
    upcoming: list.filter((d) => d.status === 'OPEN').sort(byDate),
    missed: list.filter((d) => d.status === 'MISSED').sort(byDate),
    done: list.filter((d) => d.status === 'DONE').sort(byDate),
  };
}

/** Die nächste offene Frist (heute oder später) – für den Hinweis oben in der Liste. */
export function nextDeadline(groups: DeadlineGroups, today: string): DeadlineDto | null {
  return groups.upcoming.find((d) => dayDiff(today, d.dueOn) >= 0) ?? null;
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
