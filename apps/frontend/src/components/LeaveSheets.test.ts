// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App, type Component } from 'vue';
import LeaveEntrySheet from './LeaveEntrySheet.vue';
import LeaveSettingsSheet from './LeaveSettingsSheet.vue';
import { api, type LeaveEntryDto, type LeaveSettingsDto } from '../api/client';

const mounted: App[] = [];

async function flush() {
  for (let i = 0; i < 3; i++) {
    await nextTick();
    await new Promise((r) => setTimeout(r, 0));
  }
}
async function mount(component: Component, props: Record<string, unknown>) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(component, props) });
  app.mount(host);
  mounted.push(app);
  await flush();
  return document.body; // das Sheet teleportiert sich in den Body
}
afterEach(() => {
  mounted.forEach((app) => app.unmount());
  mounted.length = 0;
  vi.restoreAllMocks();
});

const text = (body: HTMLElement) => (body.textContent ?? '').replace(/\s+/g, ' ');
const button = (body: HTMLElement, name: string) =>
  [...body.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === name) as HTMLButtonElement;
const click = async (el: Element) => { el.dispatchEvent(new Event('click', { bubbles: true })); await flush(); };
async function type(el: HTMLInputElement | HTMLSelectElement, value: string) {
  el.value = value;
  el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }));
  await flush();
}
/** Tag im geöffneten Kalender antippen (Beschriftung wie „Dienstag, 4. Mai 2027“). */
async function pickDate(body: HTMLElement, spoken: string) {
  await click(body.querySelector('button[aria-haspopup="dialog"]')!);
  for (let i = 0; i < 12 && !body.querySelector(`button[aria-label^="${spoken}"]:not([disabled])`); i++) {
    await click(body.querySelector('button[aria-label="Nächster Monat"]')!);
  }
  await click(body.querySelector(`button[aria-label^="${spoken}"]`)!);
}
const submit = async (body: HTMLElement) => {
  body.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
  await flush();
};

describe('Eintrag der Urlaubstage', () => {
  const entry: LeaveEntryDto = { id: 'e1', date: '2027-05-04', kind: 'BLOCKED', note: 'Projektabschluss' };

  it('trägt einen Sperrtag mit Hinweis ein, meldet ihn zurück und schließt', async () => {
    const add = vi.spyOn(api, 'addLeaveEntry').mockResolvedValue(entry);
    const saved = vi.fn();
    const close = vi.fn();
    const body = await mount(LeaveEntrySheet, { year: 2027, onSaved: saved, onClose: close });
    expect(text(body)).toContain('Eintrag hinzufügen');
    expect(text(body)).toContain('Ein Sperrtag ist ein Tag, an dem du keinen Urlaub nehmen kannst');

    // ohne Tag lässt sich das Formular nicht abschicken; Urlaubstag ist voreingestellt
    expect(button(body, 'Hinzufügen').disabled).toBe(true);
    expect(button(body, 'Urlaubstag').getAttribute('aria-pressed')).toBe('true');
    expect(button(body, 'Sperrtag').getAttribute('aria-pressed')).toBe('false');
    // der Kalender öffnet im Januar des Jahres; Tage davor sind gesperrt
    await click(body.querySelector('button[aria-haspopup="dialog"]')!);
    expect(text(body)).toContain('Januar 2027');
    expect((body.querySelector('button[aria-label^="Montag, 28. Dezember 2026"]') as HTMLButtonElement).disabled).toBe(true);
    await click(body.querySelector('button[aria-label="Nächster Monat"]')!);
    await click(body.querySelector('button[aria-label="Nächster Monat"]')!);
    await click(body.querySelector('button[aria-label="Nächster Monat"]')!);
    await click(body.querySelector('button[aria-label="Nächster Monat"]')!);
    await click(body.querySelector('button[aria-label^="Dienstag, 4. Mai 2027"]')!);
    await click(button(body, 'Sperrtag'));
    expect(button(body, 'Sperrtag').getAttribute('aria-pressed')).toBe('true');
    expect(button(body, 'Urlaubstag').getAttribute('aria-pressed')).toBe('false');
    await type(body.querySelector<HTMLInputElement>('input[maxlength="500"]')!, ' Projektabschluss ');
    expect(button(body, 'Hinzufügen').disabled).toBe(false);
    await submit(body);

    expect(add).toHaveBeenCalledTimes(1);
    expect(add).toHaveBeenCalledWith({ date: '2027-05-04', kind: 'BLOCKED', note: 'Projektabschluss' });
    expect(saved).toHaveBeenCalledWith(entry);
    expect(close).toHaveBeenCalled();
  });

  it('ohne Hinweis wird null geschickt; ein Fehler des Backends steht am Formular und die Eingabe bleibt', async () => {
    const leave: LeaveEntryDto = { id: 'e2', date: '2027-05-07', kind: 'LEAVE', note: null };
    vi.spyOn(api, 'addLeaveEntry')
      .mockRejectedValueOnce(new Error('Für diesen Tag gibt es schon einen Eintrag.'))
      .mockResolvedValueOnce(leave);
    const saved = vi.fn();
    const close = vi.fn();
    const body = await mount(LeaveEntrySheet, { year: 2027, onSaved: saved, onClose: close });

    await pickDate(body, 'Freitag, 7. Mai 2027'); // der Kalender öffnet im Januar, das Helferlein blättert bis zum Mai

    await submit(body);
    expect(text(body)).toContain('Für diesen Tag gibt es schon einen Eintrag.');
    expect(saved).not.toHaveBeenCalled();
    expect(close).not.toHaveBeenCalled();
    expect(text(body)).toContain('7. Mai 2027');

    await submit(body); // zweiter Versuch mit demselben Formular
    expect(saved).toHaveBeenCalledWith(leave);
    expect(close).toHaveBeenCalled();
  });
});

describe('Einstellungen der Urlaubstage', () => {
  const settings: LeaveSettingsDto = { year: 2027, allowanceDays: 30, workingDays: [1, 2, 3, 4, 5], subdivision: null };

  it('prüft das Kontingent am Formular, bevor es gespeichert wird', async () => {
    const save = vi.spyOn(api, 'saveLeaveSettings');
    const saved = vi.fn();
    const body = await mount(LeaveSettingsSheet, { year: 2027, settings, onSaved: saved, onClose: vi.fn() });
    expect(text(body)).toContain('Urlaubstage 2027');
    expect(text(body)).not.toContain('Das Urlaubskontingent ist eine ganze Zahl'); // erst nach dem ersten Versuch

    await type(body.querySelector<HTMLInputElement>('#leave-allowance')!, 'abc');
    await submit(body);
    expect(text(body)).toContain('Das Urlaubskontingent ist eine ganze Zahl von Tagen, z. B. 30.');
    expect(save).not.toHaveBeenCalled();
    expect(saved).not.toHaveBeenCalled();
  });

  it('speichert Kontingent, Arbeitstage (sortiert) und Region – und lässt den letzten Arbeitstag nicht weg', async () => {
    const savedSettings: LeaveSettingsDto = { year: 2027, allowanceDays: 28, workingDays: [1, 2, 3, 4], subdivision: 'nw' };
    const save = vi.spyOn(api, 'saveLeaveSettings').mockResolvedValue(savedSettings);
    const saved = vi.fn();
    const close = vi.fn();
    const body = await mount(LeaveSettingsSheet, { year: 2027, settings, onSaved: saved, onClose: close });

    // vier Tage abwählen: der Freitag bleibt gesetzt und lässt sich als letzter nicht mehr abwählen
    for (const day of ['Mo', 'Di', 'Mi', 'Do']) await click(button(body, day));
    expect(['Mo', 'Di', 'Mi', 'Do'].map((d) => button(body, d).getAttribute('aria-pressed'))).toEqual(['false', 'false', 'false', 'false']);
    await click(button(body, 'Fr'));
    expect(button(body, 'Fr').getAttribute('aria-pressed')).toBe('true');
    // alles wieder an und dafür Freitag frei
    for (const day of ['Mo', 'Di', 'Mi', 'Do']) await click(button(body, day));
    await click(button(body, 'Fr'));
    expect(button(body, 'Fr').getAttribute('aria-pressed')).toBe('false');

    await type(body.querySelector<HTMLInputElement>('#leave-allowance')!, ' 28 ');
    await type(body.querySelector<HTMLSelectElement>('select')!, 'nw');
    await submit(body);

    expect(save).toHaveBeenCalledWith(2027, { allowanceDays: 28, workingDays: [1, 2, 3, 4], subdivision: 'nw' });
    expect(saved).toHaveBeenCalledWith(savedSettings);
    expect(close).toHaveBeenCalled();
  });
});
