import { describe, expect, it } from 'vitest';
import { FieldProblem, caught, errorSummary } from './formErrors';

const LABELS: Record<string, string> = { from: 'Von', to: 'Nach', date: 'Abfahrt', time: 'Uhrzeit', rate: 'Kurs' };
const labelOf = (field: string) => LABELS[field];
const missing = (...fields: string[]) => fields.map((field) => ({ field, message: `${field} fehlt`, missing: true }));

describe('errorSummary', () => {
  it('zählt die fehlenden Angaben und nennt höchstens drei', () => {
    expect(errorSummary([], labelOf)).toBeNull();
    expect(errorSummary(missing('from'), labelOf)).toBe('Eine Angabe fehlt noch: Von');
    expect(errorSummary(missing('from', 'to'), labelOf)).toBe('Zwei Angaben fehlen noch: Von und Nach');
    expect(errorSummary(missing('from', 'to', 'date'), labelOf)).toBe('Drei Angaben fehlen noch: Von, Nach und Abfahrt');
    expect(errorSummary(missing('from', 'to', 'date', 'time'), labelOf)).toBe('4 Angaben fehlen noch: Von, Nach, Abfahrt\u00a0…');
  });

  it('bittet um Prüfung, wenn eine Angabe nicht stimmt', () => {
    expect(errorSummary([{ field: 'rate', message: 'Der Kurs muss größer als 0 sein.' }], labelOf)).toBe('Bitte prüfen: Kurs');
  });

  it('zeigt die Meldung selbst, wenn sie zu keinem sichtbaren Feld gehört', () => {
    expect(errorSummary([{ field: '', message: 'Eine Tour hat höchstens 30 Stopps.' }], labelOf)).toBe('Eine Tour hat höchstens 30 Stopps.');
  });
});

describe('caught', () => {
  it('macht aus dem ersten Verstoß einen Feldfehler', () => {
    expect(caught(() => 1)).toEqual([]);
    expect(caught(() => { throw new FieldProblem('rate', 'Kurs fehlt.'); })).toEqual([{ field: 'rate', message: 'Kurs fehlt.' }]);
    expect(caught(() => { throw new Error('Allgemein.'); })).toEqual([{ field: '', message: 'Allgemein.' }]);
  });
});
