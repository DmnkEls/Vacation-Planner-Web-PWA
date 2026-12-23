// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { openApp, settle, until, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => { ui?.close(); vi.restoreAllMocks(); });

const tabs = () => [...document.querySelectorAll<HTMLButtonElement>('[role="tab"]')];
const selected = () => document.querySelector('[role="tab"][aria-selected="true"]')!.textContent;
const list = (heading: string) => {
  const h2 = [...document.querySelectorAll('h2')].find((x) => x.textContent === heading);
  return [...(h2?.nextElementSibling?.querySelectorAll('li') ?? [])].map((li) => li.querySelector('.break-words')!.textContent);
};
async function open(path: string, text: string) {
  ui = await openApp(path);
  await ui.see(text);
}

describe('Tagesplan', () => {
  it('trennt den festen Plan von den Ideen und beginnt am ersten Tag mit Programm', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    expect(list('Fester Plan')).toEqual(['Bootstour zur Benagil-Höhle']);
    expect(list('Ideen für diesen Tag')).toEqual(['Strandtag an der Praia de Marinha', 'Abendessen in Ferragudo']);
    expect(selected()).toMatch(/, 3 Einträge$/);
    expect(document.querySelector('#day-panel')!.getAttribute('aria-labelledby')).toBe(tabs().find((t) => t.ariaSelected === 'true' || t.getAttribute('aria-selected') === 'true')!.id);
    expect(ui.text()).toContain('Gebucht');
  });

  it('wechselt den Tag per Tipp und Pfeiltaste und merkt ihn sich in der Adresse', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    const at = tabs().findIndex((t) => t.getAttribute('aria-selected') === 'true');
    tabs()[at + 1].click();
    await ui.see('An diesem Tag ist noch nichts geplant');
    const date = ui.router.currentRoute.value.query.date;
    expect(`day-tab-${date}`).toBe(tabs()[at + 1].id);
    tabs()[at + 1].dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    await ui.see('Markt in Portimão');
    expect(document.activeElement).toBe(tabs()[at + 2]);
  });

  it('öffnet den Tag aus einem Link und nimmt ihn für den neuen Eintrag', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    const last = tabs().at(-1)!;
    const date = last.id.replace('day-tab-', '');
    await ui.go(`/trips/t1/activities?date=${date}`);
    expect(selected()).toBe(last.textContent);
    await ui.click('Aktivität hinzufügen');
    expect(ui.field<HTMLSelectElement>('Reisetag').value).toBe(date);
  });

  it('enthält keinen Import mehr', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    expect(ui.text()).not.toMatch(/Buchung hochladen|Mail-Text|Reiseplan\.pdf/);
  });

  it('zeigt Mitreisenden ohne Schreibrecht den Eintrag, aber keine Knöpfe zum Ändern', async () => {
    vi.spyOn(api, 'listActivities').mockResolvedValue((await api.listActivities('t1')).map((a) => ({ ...a, tripId: 't2' })));
    ui = await openApp('/trips/t2/activities');
    await ui.see('Bootstour');
    expect(ui.hasButton('Aktivität hinzufügen')).toBe(false);
    await ui.click(/Bootstour/);
    await ui.see('Tickets online vorbestellen');
    for (const name of ['Bearbeiten', 'Aktivität löschen', 'Nach oben']) expect(ui.hasButton(name)).toBe(false);
  });
});

describe('Aktivität im Detail', () => {
  it('zeigt Ort, Link, Kosten und Notizen', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    await ui.click(/Bootstour/);
    const dialog = document.querySelector('[role="dialog"]')!;
    expect(dialog.textContent).toMatch(/10:00.Uhr.*Gebucht.*Ausflug · 45,00.€.*Benagil.*example\.test.*Tickets online vorbestellen/s);
    expect([...dialog.querySelectorAll('a')].map((a) => a.host)).toEqual(['www.google.com', 'example.test']);
    expect(ui.hasButton('Nach oben')).toBe(false); // feste Termine stehen nach der Uhrzeit
  });

  it('verschiebt eine Idee sofort und speichert die Folge', async () => {
    const save = vi.spyOn(api, 'orderActivities');
    await open('/trips/t1/activities', 'Bootstour');
    await ui.click(/^Strandtag/);
    await ui.see('Platz 1 von 2');
    expect(ui.button('Nach oben').disabled).toBe(true);
    ui.button('Nach unten').focus();
    await ui.click('Nach unten');
    await ui.see('Platz 2 von 2');
    expect(document.activeElement).toBe(ui.button('Nach oben')); // der Fokus geht nicht verloren
    expect(list('Ideen für diesen Tag')).toEqual(['Abendessen in Ferragudo', 'Strandtag an der Praia de Marinha']);
    expect(save).toHaveBeenCalledExactlyOnceWith('t1', expect.any(String), ['ac1', 'ac3', 'ac2']);
    await ui.click('Nach oben');
  });

  it('stellt die alte Folge wieder her, wenn das Speichern scheitert', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    const before = list('Ideen für diesen Tag');
    vi.spyOn(api, 'orderActivities').mockRejectedValue(new Error('Bitte neu laden.'));
    await ui.click(/^Strandtag/);
    await ui.click('Nach unten');
    await ui.see('Bitte neu laden.');
    await until(() => list('Ideen für diesen Tag').join() === before.join(), 'alte Reihenfolge');
  });

  it('fragt vor dem Löschen nach und bleibt danach auf dem Tag', async () => {
    await open('/trips/t3/activities', 'Fjordkurs');
    const day = selected()!.split(',')[0];
    await ui.click(/Fjordkurs/);
    await ui.click('Aktivität löschen');
    await ui.see('Aktivität löschen?');
    await ui.click('Löschen');
    await settle(200);
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(ui.hasButton(/Fjordkurs/)).toBe(false);
    expect(selected()).toContain(day);
  });
});

describe('Formular', () => {
  it('legt eine Idee ohne Uhrzeit an', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    await ui.click('Aktivität hinzufügen');
    await ui.type('Titel', 'Sonnenuntergang am Leuchtturm');
    await ui.submit();
    await until(() => list('Ideen für diesen Tag').includes('Sonnenuntergang am Leuchtturm'), 'neue Idee');
  });

  it('nennt fehlende Titel am Feld, auch bei den Stopps einer Tour', async () => {
    await open('/trips/t1/activities', 'Bootstour');
    await ui.click('Aktivität hinzufügen');
    await ui.submit();
    expect(document.activeElement?.id).toBe('activity-title');
    expect(ui.errorAt('activity-title')).toBe('Trag ein, was ihr vorhabt.');
    expect(ui.formMessage()).toBe('Eine Angabe fehlt noch: Titel');
    await ui.type('Titel', 'Küstenwanderung');
    await ui.click(/^Tour/);
    await ui.click(/Stopp hinzufügen/);
    document.querySelector<HTMLInputElement>('#activity-stop-0-note')!.value = 'Picknick';
    document.querySelector('#activity-stop-0-note')!.dispatchEvent(new Event('input', { bubbles: true }));
    await ui.submit();
    expect(document.activeElement?.id).toBe('activity-stop-0');
    expect(ui.errorAt('activity-stop-0')).toBe('Stopp 1 braucht einen Namen.');
    expect(ui.formMessage()).toBe('Bitte prüfen: Ort von Stopp 1');
  });

  it('bearbeitet einen Eintrag in Fremdwährung und zeigt danach die neuen Werte', async () => {
    await open('/trips/t3/activities', 'Bahn nach Voss');
    await ui.click(/Bahn nach Voss/);
    await ui.click('Bearbeiten');
    await ui.see('Aktivität bearbeiten');
    expect(ui.text()).toMatch(/NOK/);
    expect(ui.text()).not.toContain('Am Vortag erinnern'); // die Einstellung liegt unter „Mehr“
    await ui.type('Notizen', 'Regenjacke mitnehmen');
    await ui.submit();
    await until(() => !ui.text().includes('Aktivität bearbeiten'), 'Formular zu');
    expect(document.querySelector('[role="dialog"]')!.textContent).toContain('Regenjacke mitnehmen');
  });
});
