import { describe, expect, it } from 'vitest';
import { anyRunning, fileProblem, importTitle } from './bookingImports';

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
});
