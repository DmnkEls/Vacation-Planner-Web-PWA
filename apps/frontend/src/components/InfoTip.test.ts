// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import InfoTip from './InfoTip.vue';
import { helpTexts } from '../lib/helpTexts';

// Der Kreis steht wie in den Ansichten in einer Zeile, die umbricht (flex-wrap): Der Text rückt darunter.
const mounted: { app: App; host: HTMLElement }[] = [];

function mount(term: keyof typeof helpTexts) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({
    render: () => h('div', { class: 'flex flex-wrap items-center gap-x-1.5' }, [h('span', 'Begriff'), h(InfoTip, { term })]),
  });
  app.mount(host);
  mounted.push({ app, host });
  const button = host.querySelector('button') as HTMLButtonElement;
  const panel = () => document.getElementById(button.getAttribute('aria-describedby') ?? '') as HTMLElement;
  return { button, panel };
}

const fire = (target: EventTarget, type: string) => target.dispatchEvent(new Event(type, { bubbles: true }));
const press = (target: EventTarget, key: string) =>
  target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));
const shown = (panel: HTMLElement) => panel.style.display !== 'none';
// Betreten/Verlassen kommt als Pointer-Ereignis mit Zeigertyp (Maus, Finger, Stift).
const pointer = (target: EventTarget, type: string, pointerType = 'mouse') => {
  const init = { bubbles: false, pointerType };
  target.dispatchEvent(typeof PointerEvent === 'function' ? new PointerEvent(type, init) : Object.assign(new Event(type, init), { pointerType }));
};
/** Maus fährt auf den Kreis: betreten, dann bewegen. */
const hover = (target: EventTarget) => { pointer(target, 'pointerenter'); pointer(target, 'pointermove'); };
const settle = async () => { await nextTick(); await nextTick(); };
// Zeit vorspulen und danach das Neu-Rendern abwarten (v-show setzt das DOM erst im nächsten Takt).
const advance = async (ms: number) => { vi.advanceTimersByTime(ms); await settle(); };

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => {
  mounted.forEach((m) => m.app.unmount());
  mounted.length = 0;
  vi.useRealTimers();
  document.body.replaceChildren();
});

describe('InfoTip: Verknüpfung für Hilfsmittel', () => {
  it('ist ein beschrifteter Button, dessen Text über aria-describedby fest verknüpft ist – ohne title', async () => {
    const { button, panel } = mount('costsBooked');
    await settle();
    expect(button.getAttribute('type')).toBe('button');
    expect(button.getAttribute('aria-label')).toBe('Erklärung zu Gebucht');
    expect(button.hasAttribute('title')).toBe(false);
    expect(panel().id).toMatch(/^info-costsBooked-/);
    expect(panel().textContent).toBe(helpTexts.costsBooked.text);
    expect(button.getAttribute('aria-describedby')).toBe(panel().id);
    expect(button.getAttribute('aria-controls')).toBe(panel().id);
  });

  it('ist zu Beginn geschlossen und zeigt den Text mit dem Öffnen', async () => {
    const { button, panel } = mount('costsSplit');
    await settle();
    expect(shown(panel())).toBe(false);
    expect(button.getAttribute('aria-expanded')).toBe('false');
    fire(button, 'focus');
    await settle();
    expect(shown(panel())).toBe(true);
    expect(button.getAttribute('aria-expanded')).toBe('true');
  });

  it('gibt zwei Kreisen mit demselben Begriff unterschiedliche Ids', async () => {
    const a = mount('costsPayments');
    const b = mount('costsPayments');
    await settle();
    expect(a.panel().id).not.toBe(b.panel().id);
  });
});

describe('InfoTip: Tastatur', () => {
  it('öffnet beim Anspringen und schließt kurz nachdem der Fokus weiterwandert', async () => {
    const { button, panel } = mount('roles');
    fire(button, 'focus');
    await settle();
    expect(shown(panel())).toBe(true);
    fire(button, 'blur');
    await settle();
    expect(shown(panel())).toBe(true); // kurze Verzögerung, nicht sofort
    await advance(179);
    expect(shown(panel())).toBe(true);
    await advance(2);
    expect(shown(panel())).toBe(false);
  });

  it('schließt mit Esc und reicht Esc nicht weiter – ein darüberliegendes Sheet bleibt offen', async () => {
    const { button, panel } = mount('costsRate');
    const sheet: Event[] = [];
    const onSheetKey = (e: Event) => sheet.push(e);
    window.addEventListener('keydown', onSheetKey);
    fire(button, 'focus');
    await settle();
    press(button, 'Escape');
    await settle();
    expect(shown(panel())).toBe(false);
    expect(sheet).toHaveLength(0); // Esc galt nur dem Kreis
    press(button, 'Escape');
    expect(sheet).toHaveLength(1); // kein Kreis offen: Esc erreicht das Sheet wie sonst auch
    window.removeEventListener('keydown', onSheetKey);
  });
});

describe('InfoTip: Maus', () => {
  it('öffnet beim Überfahren und bleibt offen, solange Maus oder Fokus auf Kreis oder Text stehen', async () => {
    const { button, panel } = mount('costsSettlement');
    hover(button);
    await settle();
    expect(shown(panel())).toBe(true);
    pointer(button, 'pointerleave');
    await advance(100);
    pointer(panel(), 'pointerenter'); // die Maus wandert vom Kreis in den Text
    await advance(1000);
    expect(shown(panel())).toBe(true);
    pointer(panel(), 'pointerleave');
    await advance(200);
    expect(shown(panel())).toBe(false);
  });

  it('bleibt zu, wenn der Kreis nur unter dem ruhenden Mauszeiger auftaucht', async () => {
    const { button, panel } = mount('tripPeriods');
    pointer(button, 'pointerenter');
    await advance(1000);
    expect(shown(panel())).toBe(false);
    pointer(button, 'pointermove');
    await settle();
    expect(shown(panel())).toBe(true);
  });

  it('schließt nach dem Verlassen mit kurzer Verzögerung', async () => {
    const { button, panel } = mount('inviteLink');
    hover(button);
    await settle();
    pointer(button, 'pointerleave');
    await advance(179);
    expect(shown(panel())).toBe(true);
    await advance(2);
    expect(shown(panel())).toBe(false);
  });
});

describe('InfoTip: Antippen', () => {
  it('öffnet beim ersten Antippen – Fokus und Klick derselben Berührung schließen nicht gleich wieder', async () => {
    const { button, panel } = mount('costsBooked');
    pointer(button, 'pointerenter', 'touch');
    fire(button, 'focus');
    await settle();
    fire(button, 'click');
    await settle();
    expect(shown(panel())).toBe(true);
  });

  it('bleibt nach einem Antippen offen, obwohl der Browser hinterher „Maus verlässt“ meldet', async () => {
    const { button, panel } = mount('costsSplitPersons');
    fire(button, 'click');
    await settle();
    pointer(button, 'pointerleave', 'touch');
    pointer(panel(), 'pointerleave', 'touch');
    await advance(1000);
    expect(shown(panel())).toBe(true);
  });

  it('schließt beim zweiten Antippen', async () => {
    const { button, panel } = mount('costsBooked');
    fire(button, 'focus');
    await settle();
    fire(button, 'click');
    await settle();
    pointer(button, 'pointerleave', 'touch');
    await advance(500);
    fire(button, 'click');
    await settle();
    expect(shown(panel())).toBe(false);
    fire(button, 'click');
    await settle();
    expect(shown(panel())).toBe(true);
  });

  it('schließt beim Antippen außerhalb, nicht aber auf Kreis oder Text', async () => {
    const { button, panel } = mount('offlinePending');
    fire(button, 'click');
    await settle();
    expect(shown(panel())).toBe(true);
    fire(panel(), 'pointerdown');
    await settle();
    expect(shown(panel())).toBe(true);
    fire(button, 'pointerdown');
    await settle();
    expect(shown(panel())).toBe(true);
    fire(document.body, 'pointerdown');
    fire(document.body, 'pointerup');
    await advance(200);
    expect(shown(panel())).toBe(false);
  });

  it('verschiebt nichts unter dem Finger: zu erst nach dem Loslassen, auch bei langem Drücken', async () => {
    const { button, panel } = mount('tripPeriods');
    fire(button, 'focus');
    fire(button, 'click');
    await settle();
    fire(document.body, 'pointerdown');
    fire(button, 'blur');
    pointer(button, 'pointerleave');
    await advance(2000);
    expect(shown(panel())).toBe(true);
    fire(document.body, 'pointerup');
    fire(document.body, 'click');
    await settle();
    expect(shown(panel())).toBe(true); // der Tipp ist angekommen, bevor sich etwas bewegt
    await advance(200);
    expect(shown(panel())).toBe(false);
  });

  it('schließt auch, wenn aus dem Tippen ein Wischen wird', async () => {
    const { button, panel } = mount('tripPeriods');
    fire(button, 'click');
    await settle();
    fire(document.body, 'pointerdown');
    fire(document.body, 'pointercancel');
    await advance(200);
    expect(shown(panel())).toBe(false);
  });
});

describe('InfoTip: nur ein Kreis offen', () => {
  it('schließt den vorherigen Kreis, wenn ein anderer geöffnet wird', async () => {
    const a = mount('costsEstimated');
    const b = mount('costsBooked');
    fire(a.button, 'focus');
    await settle();
    expect(shown(a.panel())).toBe(true);
    hover(b.button);
    await settle();
    expect(shown(a.panel())).toBe(false);
    expect(shown(b.panel())).toBe(true);
  });
});
