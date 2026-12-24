import { describe, expect, it } from 'vitest';
import { anyRunning, enteredLine, fileProblem, importTitle, recognizedLine } from './bookingImports';

describe('Buchung importieren (#114)', () => {
  it('prüft Dateien wie das Backend', () => {
    expect(fileProblem({ size: 100, type: 'application/pdf', name: 'a.pdf' })).toBeNull();
    expect(fileProblem({ size: 100, type: '', name: 'Bestätigung.EML' })).toBeNull();
    expect(fileProblem({ size: 100, type: 'application/zip', name: 'a.zip' })).toMatch(/Format/);
    expect(fileProblem({ size: 11 * 1024 * 1024, type: 'image/png', name: 'a.png' })).toMatch(/10 MB/);
  });

  it('zeigt Titel und erkennt laufende Aufträge', () => {
    expect(importTitle({ fileName: null, source: 'TEXT' })).toBe('Geteilter Text');
    expect(anyRunning([{ status: 'DONE' }, { status: 'QUEUED' }] as never)).toBe(true);
  });

  it('sagt, was erkannt wurde', () => {
    expect(recognizedLine({ recognized: '2 Flüge' })).toBe('2 Flüge erkannt, noch nicht eingetragen');
    expect(recognizedLine({ recognized: null })).toBe('Noch nicht eingetragen');
  });

  it('fasst zusammen, was in der Reise steht', () => {
    const items = [
      { kind: 'ROUTE', id: '1', summary: 'Flug LH 1172 FRA → LIS am 20.12.' }, { kind: 'ROUTE', id: '2', summary: 'Flug LH 1173 LIS → FRA am 27.12.' },
      { kind: 'ROUTE', id: '3', summary: 'Zug ICE 599 Fulda → Frankfurt' }, { kind: 'STAY', id: '4', summary: 'Casa da Praia' },
    ] as const;
    expect(enteredLine({ items: [...items] }, 'Portugal 2027')).toBe('2 Flüge, 1 Strecke, 1 Unterkunft in „Portugal 2027“');
    expect(enteredLine({ items: [] }, null)).toBe('Eingetragen');
  });
});
