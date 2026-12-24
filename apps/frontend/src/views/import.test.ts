// @vitest-environment happy-dom
// Buchung importieren: eine Seite ohne Scrollen. Einzelheiten und das Textfeld öffnen sich im Fenster.
import { afterEach, describe, expect, it, vi } from 'vitest';
import * as client from '../api/client';
import type { BookingImportDto } from '../api/client';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('../api/client', async (load) => { const real = await load<typeof client>(); return { ...real, uploadBooking: vi.fn(real.uploadBooking) }; });

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); });

const inDialog = () => document.querySelector('[role="dialog"]')?.textContent?.replace(/\s+/g, ' ') ?? '';
const entry = (over: Partial<BookingImportDto>): BookingImportDto => ({
  id: 'x', status: 'DONE', tripId: 't1', fileName: 'x.pdf', source: 'PDF', message: null, items: [], createdAt: '2026-12-06T08:00:00Z', finishedAt: null, ...over,
});
const pick = async (...files: File[]) => {
  const input = document.querySelector<HTMLInputElement>('input[type="file"]')!;
  Object.defineProperty(input, 'files', { value: files, configurable: true });
  input.dispatchEvent(new Event('change'));
  await settle(600);
};
const pdf = (name: string) => new File(['%PDF'], name, { type: 'application/pdf' });

describe('Buchung importieren', () => {
  it('lädt gewählte Dateien sofort hoch, ohne zweiten Knopf', async () => {
    ui = await openApp('/import');
    await ui.see('Hotel-Scan.jpg');
    await pick(pdf('Fähre.pdf'), pdf('Zug.pdf'));
    expect(ui.text()).toMatch(/Wird ausgewertet.*Fähre\.pdf.*Zug\.pdf|Wird ausgewertet.*Zug\.pdf.*Fähre\.pdf/);
  });

  it('nennt eine ungeeignete Datei beim Namen und lädt dann nichts hoch', async () => {
    ui = await openApp('/import');
    await ui.see('Hotel-Scan.jpg');
    await pick(pdf('Gut.pdf'), new File(['x'], 'Archiv.zip', { type: 'application/zip' }));
    expect(document.querySelector('[role="alert"]')?.textContent).toMatch(/^Archiv\.zip: Dieses Format/);
    expect(ui.text()).not.toContain('Gut.pdf');
  });

  it('lädt den Rest hoch, wenn eine Datei scheitert, und nennt sie', async () => {
    ui = await openApp('/import');
    await ui.see('Hotel-Scan.jpg');
    vi.mocked(client.uploadBooking).mockRejectedValueOnce(new Error('Keine Verbindung.'));
    await pick(pdf('Fähre.pdf'), pdf('Zug.pdf'));
    expect(document.querySelector('[role="alert"]')?.textContent).toBe('Nicht hochgeladen: Fähre.pdf. Keine Verbindung.');
    expect(ui.text()).toMatch(/Wird ausgewertet.*Zug\.pdf/);
  });

  it('zeigt Einzelheiten erst nach dem Antippen', async () => {
    ui = await openApp('/import');
    await ui.see('2 Flüge in „Portugal 2027“');
    expect(ui.text()).not.toMatch(/LH 1172|nicht rechtzeitig/);
    await ui.click(/^Lufthansa-Bestaetigung\.pdf/);
    expect(inDialog()).toMatch(/Eingetragen.*LH 1172.*LH 1173.*Zu „Portugal 2027“/);
    await ui.click('Schließen');
    await ui.click(/^Mietwagen\.pdf/);
    expect(inDialog()).toMatch(/Nicht eingetragen.*nicht rechtzeitig geantwortet/);
    await ui.click('Nochmal versuchen');
    await settle(600);
    expect(inDialog()).toBe('');
    expect(ui.text()).toContain('Wird ausgewertet');
  });

  it('öffnet nach dem Eintragen mit Hinweis den Eintrag', async () => {
    vi.spyOn(client.api, 'bookingImports').mockResolvedValue([entry({ id: 'neu', message: 'Flug LH 1172 war schon eingetragen.' })]);
    ui = await openApp('/import?eintrag=neu');
    await ui.see('Hinweis');
    expect(inDialog()).toContain('war schon eingetragen');
  });

  it('zeigt unter „Zuletzt“ vier Einträge, den Rest auf Wunsch', async () => {
    vi.spyOn(client.api, 'bookingImports').mockResolvedValue([1, 2, 3, 4, 5, 6].map((n) => entry({ id: `i${n}`, fileName: `Beleg-${n}.pdf` })));
    ui = await openApp('/import');
    await ui.see('Beleg-4.pdf');
    expect(ui.text()).not.toContain('Beleg-5.pdf');
    await ui.click('Alle anzeigen');
    expect(ui.text()).toContain('Beleg-6.pdf');
  });

  it('erklärt den Ablauf nur, solange nichts importiert ist, und nicht, wenn die Liste fehlt', async () => {
    const list = vi.spyOn(client.api, 'bookingImports').mockResolvedValue([]);
    ui = await openApp('/import');
    await ui.see('So geht’s');
    ui.close();
    list.mockRejectedValue(new Error('offline'));
    ui = await openApp('/import');
    await ui.see('Datei wählen');
    await settle(300);
    expect(ui.text()).not.toContain('So geht’s');
  });
});
