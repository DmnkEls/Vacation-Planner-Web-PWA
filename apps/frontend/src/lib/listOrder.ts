// Reihenfolge der Listen, die das Backend ungeordnet liefert (#216): Ausgaben nach Datum, Teilnehmer mit dem
// Organisator zuerst, Packlisten-Vorlagen nach Name. Die Funktionen geben neue Arrays zurück.
import type { ExpenseDto, ParticipantDto, PackingTemplateDto } from '../api/client';

/** Ausgaben nach Datum, älteste zuerst; ohne Datum ans Ende, bei gleichem Datum nach Beschreibung. */
export function sortExpenses(list: readonly ExpenseDto[]): ExpenseDto[] {
  return [...list].sort((a, b) => {
    if (!a.date !== !b.date) return a.date ? -1 : 1;
    const byDate = (a.date ?? '').localeCompare(b.date ?? '');
    return byDate || (a.description ?? '').localeCompare(b.description ?? '', 'de');
  });
}

const ROLE_RANK: Record<string, number> = { OWNER: 0, EDITOR: 1, VIEWER: 2 };

/** Teilnehmer: Organisator zuerst, dann Bearbeiter, dann Betrachter; innerhalb einer Rolle nach Name. */
export function sortParticipants(list: readonly ParticipantDto[]): ParticipantDto[] {
  return [...list].sort((a, b) =>
    (ROLE_RANK[a.role] ?? 9) - (ROLE_RANK[b.role] ?? 9)
    || (a.displayName ?? '').localeCompare(b.displayName ?? '', 'de'));
}

/** Vorlagen alphabetisch nach Name. */
export function sortTemplates(list: readonly PackingTemplateDto[]): PackingTemplateDto[] {
  return [...list].sort((a, b) => a.name.localeCompare(b.name, 'de'));
}
