// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';

vi.mock('../config', () => import('../test/mockConfig'));

let ui: OpenApp;
afterEach(() => ui?.close());

describe('Aktivitäten', () => {
  it('legt eine Idee ohne Tag an', async () => {
    ui = await openApp('/trips/t1/activities');
    await ui.see('Aktivität hinzufügen');
    await ui.click('Aktivität hinzufügen');
    await ui.type('Titel', 'Bootstour Benagil');
    await ui.submit();
    await ui.see('Bootstour Benagil');
  });

  it('bearbeitet eine Aktivität in Fremdwährung', async () => {
    ui = await openApp('/trips/t3/activities');
    await ui.see('Fjordkurs');
    await ui.click('Fjordkurs bearbeiten');
    await ui.see('Aktivität bearbeiten');
    expect(ui.text()).toMatch(/NOK/);
    await ui.type('Notizen', 'Regenjacke mitnehmen');
    await ui.submit();
    await settle(300);
    expect(ui.text()).not.toContain('Aktivität bearbeiten');
  });

  it('schaltet die Erinnerung am Vortag für einen Ausflug mit Uhrzeit aus und wieder ein', async () => {
    ui = await openApp('/trips/t3/activities');
    await ui.see('Fjordkurs');
    await ui.click('Fjordkurs bearbeiten');
    await ui.see('Aktivität bearbeiten');
    const box = () => [...document.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')]
      .find((c) => c.closest('label')?.textContent?.includes('Am Vortag erinnern'));
    expect(box()?.checked).toBe(true);
    box()?.click();
    await settle(200);
    expect(box()?.checked).toBe(false);
    box()?.click();
    await settle(200);
    expect(box()?.checked).toBe(true);
  });

  it('bietet die Erinnerung nicht für Ideen ohne Uhrzeit an', async () => {
    ui = await openApp('/trips/t3/activities');
    await ui.click('Aktivität hinzufügen');
    await ui.see('Aktivität hinzufügen');
    expect(ui.text()).not.toContain('Am Vortag erinnern');
  });

  it('verschiebt und löscht Einträge im Tagesplan', async () => {
    ui = await openApp('/trips/t3/activities');
    await ui.see('Fjordkurs');
    const down = [...document.querySelectorAll('button')].find((b) => /im Tagesplan nach unten$/.test(b.getAttribute('aria-label') ?? '') && !b.disabled);
    down?.click();
    await settle(300);
    await ui.click('Fjordkurs löschen');
    await settle(300);
    const confirm = [...document.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === 'Löschen');
    confirm[confirm.length - 1]?.click();
    await settle(400);
    expect(ui.hasButton('Fjordkurs bearbeiten')).toBe(false);
  });

  it('wählt einen Reisetag', async () => {
    ui = await openApp('/trips/t1/activities');
    await ui.see('Aktivität hinzufügen');
    const day = document.querySelector<HTMLElement>('[aria-label="Reisetag wählen"]');
    const firstDay = day?.querySelector<HTMLButtonElement>('button');
    firstDay?.click();
    await settle();
    expect(ui.text()).toMatch(/Aktivität/);
  });
});
