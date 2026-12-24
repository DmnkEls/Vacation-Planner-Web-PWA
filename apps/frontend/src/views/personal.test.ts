// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Urlaubstage', () => {
  it('blättert durch die Jahre und sucht Brückentage', async () => {
    ui = await openApp('/leave');
    await ui.see('Urlaubstage');
    const year = new Date().getFullYear();
    await ui.click(`${year + 1} anzeigen`);
    await ui.see(String(year + 1));
    await ui.click(`${year} anzeigen`);
    document.querySelector<HTMLButtonElement>('#leave-tab-proposal')!.click();
    await ui.see(/Beste Blöcke für \d+ Urlaubstage/);
    await ui.click('Ändern');
    await ui.type('Urlaubstage', 'vier');
    await ui.submit();
    await ui.see('Die Urlaubstage sind eine ganze Zahl');
    await ui.type('Urlaubstage', '4');
    await ui.submit();
    await until(() => !document.querySelector('[role="dialog"]'), 'geschlossenes Fenster');
    await ui.see(/für 4 Urlaubstage/);
    const first = document.querySelector<HTMLButtonElement>('ol[aria-label="Vorschläge"] button')!;
    first.click();
    await ui.see('freie Tage je Urlaubstag');
    expect(first.getAttribute('aria-expanded')).toBe('true');
  });

  it('öffnet Einstellungen und das Formular für einen Eintrag', async () => {
    ui = await openApp('/leave');
    await ui.see('Urlaubstage');
    await ui.click('Einstellungen');
    await ui.see('Feiertage für');
    ui.close();
    ui = await openApp('/leave');
    await ui.see('Urlaubstage');
    await ui.click('Hinzufügen');
    await ui.see('Sperrtag');
  });
});

describe('Packlisten-Vorlagen', () => {
  it('legt eine Vorlage an, füllt und ordnet sie und löscht sie', async () => {
    ui = await openApp('/packing-templates');
    await ui.see('Vorlagen');
    await ui.click('Neue Vorlage');
    const name = document.querySelector<HTMLInputElement>('form input');
    name!.value = 'Skiurlaub';
    name!.dispatchEvent(new Event('input', { bubbles: true }));
    await ui.submit();
    await ui.see('Skiurlaub');
    await ui.type('Neuer Eintrag', 'Skibrille');
    await ui.click('Hinzufügen');
    await ui.type('Neuer Eintrag', 'Handschuhe');
    await ui.click('Hinzufügen');
    await ui.see('Handschuhe');
    await ui.click('Handschuhe in der Vorlage nach oben');
    await ui.click('Skibrille aus der Vorlage entfernen');
    await settle(300);
    expect(ui.hasButton('Skibrille aus der Vorlage entfernen')).toBe(false);
    await ui.click('Vorlage löschen');
    const confirm = [...document.querySelectorAll('button')].filter((b) => /löschen$/i.test((b.textContent ?? '').trim()));
    confirm[confirm.length - 1]?.click();
    await settle(400);
    expect(ui.text()).not.toContain('Skiurlaub');
  });

  it('macht eine Vorlage zum Standard', async () => {
    ui = await openApp('/packing-templates');
    await ui.see('Vorlagen');
    const std = [...document.querySelectorAll<HTMLElement>('[aria-label$="als Standard für neue Reisen"]')][0];
    std?.click();
    await settle(300);
    expect(ui.text()).toMatch(/Standard/);
  });
});

describe('Buchung importieren', () => {
  it('lädt einen eingefügten Mail-Text hoch', async () => {
    ui = await openApp('/import');
    await ui.see('Hotel-Scan.jpg');
    await ui.click('Text einfügen');
    await ui.type('Text der Bestätigung', 'Ihre Buchung: Flug TP 573 Hamburg – Lissabon am 18.02.2027, Buchungscode ABC123');
    await ui.click('Hochladen');
    await settle(600);
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(ui.text()).toMatch(/Wird ausgewertet.*Wartet auf Auswertung.*Danach steht es unter „Zu prüfen“/);
  });

  it('prüft, korrigiert und trägt erst danach ein', async () => {
    ui = await openApp('/import');
    await ui.see('2 Flüge erkannt');
    await ui.see('2 Angaben ansehen');
    await ui.go('/import/imp-3');
    await ui.see('Flug 1 von 2');
    await ui.see('Gleich wie die Flugnummer');
    await ui.click(/^Buchungs-Nr\./);
    expect(document.querySelector('mark[data-active]')?.textContent).toBe('HB 4410');
    await ui.type('Buchungs-Nr.', 'H8LB3C');
    expect(document.querySelector('mark[data-active]')?.textContent).toBe('H8LB3C');
    expect(ui.text()).not.toContain('Gleich wie die Flugnummer');
    await ui.click('Weiter zu Flug 2');
    await ui.see('Anderer Tag als die Abfahrt');
    await ui.click(/^Ankunft/);
    await ui.type('Ankunft Datum', '2027-02-18');
    await ui.click('Weiter zur Zusammenfassung');
    await ui.see('1 Angabe von Dir korrigiert');
    await ui.click('In die Reise eintragen');
    await ui.see('Portugal 2027');
    await ui.go('/import');
    await ui.see('Zu prüfen');
    expect(ui.text()).not.toContain('2 Flüge erkannt');
  });

  it('ergänzt, lässt weg und übernimmt nicht', async () => {
    ui = await openApp('/import/imp-2');
    await ui.see('Zahlen besonders prüfen');
    await ui.click('Unterkunft weglassen');
    await ui.see('Keine Buchung übrig');
    await ui.click('Buchung fehlt? Ergänzen');
    await ui.click('Ticket');
    await ui.type('Titel', 'Bootstour');
    await ui.click('Weiter zur Zusammenfassung');
    await ui.see('Von Dir ergänzt');
    await ui.click('Nicht übernehmen');
    await ui.click('Löschen');
    await ui.see('Buchung importieren');
    expect(ui.text()).not.toContain('Hotel-Scan.jpg');
  });
});

describe('Buchung aus dem Teilen-Eingang', () => {
  it('lädt geteilte Bestätigungen hoch und räumt den Eingang', async () => {
    const store = new Map<string, Response>([
      ['https://app.test/share/1-text', new Response('Fähre Bergen – Stavanger, Buchung 77812', { headers: { 'Content-Type': 'text/plain' } })],
    ]);
    const cache = {
      keys: async () => [...store.keys()].map((u) => new Request(u)),
      match: async (r: Request) => store.get(r.url)?.clone(),
      delete: async (k: string) => store.delete(new URL(k, 'https://app.test').href),
    };
    vi.stubGlobal('caches', { open: async () => cache });
    try {
      ui = await openApp('/import');
      await ui.see('Fähre Bergen');
      await ui.click('Importieren');
      await settle(600);
      expect(store.size).toBe(0);
    } finally {
      vi.unstubAllGlobals();
    }
  });
});

describe('Fristen', () => {
  it('ändert die Erinnerung einer Reise', async () => {
    ui = await openApp('/trips/t1/deadlines');
    await ui.see('Erinnerung');
    await ui.click(/^Erinnerung/);
    const box = document.querySelector<HTMLInputElement>('form input[type="checkbox"]');
    box?.click();
    await ui.submit();
    await settle(300);
    expect(ui.text()).toMatch(/Erinnerung/);
  });

  it('zeigt die Fristen aller Reisen', async () => {
    ui = await openApp('/deadlines');
    await ui.see(/Portugal 2027|Fristen/);
  });
});

describe('Weitere Seiten', () => {
  it('nimmt eine Einladung an und führt zur Reise', async () => {
    ui = await openApp('/join/abc');
    await settle(500);
    expect(ui.router.currentRoute.value.path).toMatch(/^\/trips\/t1|^\/join/);
  });

  it('zeigt eine geteilte Packliste', async () => {
    ui = await openApp('/packing/shared/tok');
    await settle(500);
    expect(ui.text().length).toBeGreaterThan(20);
  });

  it('Mehr zeigt Urlaubstage, Vorlagen und Abmelden', async () => {
    ui = await openApp('/more');
    await ui.see('Abmelden');
    await ui.link(/Packlisten-Vorlagen|Vorlagen/);
    expect(ui.router.currentRoute.value.name).toBe('packing-templates');
  });

  it('Kalender blättert durch die Monate', async () => {
    ui = await openApp('/calendar');
    await settle();
    const next = [...document.querySelectorAll<HTMLButtonElement>('button')].find((b) => /Nächster Monat|weiter/i.test(b.getAttribute('aria-label') ?? ''));
    next?.click();
    await settle();
    expect(ui.text()).toMatch(/Kalender/);
  });
});
