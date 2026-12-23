// Startet die echte App mit Mock-Daten an einer Route – für Tests der Ansichten im Zusammenspiel.
// Aufrufende Testdateien brauchen oben `// @vitest-environment happy-dom` und
// `vi.mock('../config', () => import('../test/mockConfig'))` (vi.mock wirkt nur in der Testdatei selbst).
import 'fake-indexeddb/auto';
import { createApp, nextTick, type App as VueApp } from 'vue';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';
import AppRoot from '../App.vue';
import { routes } from '../router';
import { initStorage } from '../api/client';
import { useAuthStore } from '../stores/auth';
import { useMeStore } from '../stores/me';
import { parseIsoDate } from '../lib/format';

export interface OpenApp {
  app: VueApp;
  router: Router;
  root: HTMLElement;
  text: () => string;
  /** Wartet, bis der Text erscheint (der Mock antwortet nach rund 60 ms). */
  see: (text: string | RegExp, timeoutMs?: number) => Promise<void>;
  button: (name: string | RegExp) => HTMLButtonElement;
  click: (name: string | RegExp) => Promise<void>;
  type: (label: string | RegExp, value: string) => Promise<void>;
  select: (label: string | RegExp, value: string) => Promise<void>;
  /** Öffnet den Kalender eines Datumsfelds („Abfahrt“) und tippt den Tag an. */
  pickDay: (title: string, iso: string) => Promise<void>;
  field: <T extends HTMLElement = HTMLInputElement>(label: string | RegExp) => T;
  /** Meldung am Feld mit dieser Id (FormField), sonst null */
  errorAt: (id: string) => string | null;
  /** Zeile über dem Absende-Knopf, sonst null */
  formMessage: () => string | null;
  hasButton: (name: string | RegExp) => boolean;
  link: (name: string | RegExp) => Promise<void>;
  /** Klickt den Absende-Knopf des zuletzt geöffneten Formulars, wie es ein Mensch täte. */
  submit: () => Promise<void>;
  go: (path: string) => Promise<void>;
  close: () => void;
}

const tick = () => new Promise((r) => setTimeout(r, 0));

export async function settle(ms = 150): Promise<void> {
  await new Promise((r) => setTimeout(r, ms));
  await nextTick();
  await tick();
}

/**
 * Wartet, bis die Bedingung gilt. Statt fester Wartezeiten: Auf einem langsamen CI-Runner (mit Abdeckungsmessung)
 * dauert z. B. das Nachladen einer Seite länger als 150 ms, dann schlug eine Prüfung direkt nach dem Klick fehl.
 */
export async function until(cond: () => boolean, what = 'Bedingung', timeoutMs = 3000): Promise<void> {
  const start = Date.now();
  while (!cond()) {
    if (Date.now() - start > timeoutMs) throw new Error(`Zeitüberschreitung: ${what}`);
    await settle(20);
  }
}

const matches = (value: string, pattern: string | RegExp) => {
  const text = value.replace(/\s+/g, ' ').trim();
  return typeof pattern === 'string' ? text === pattern : pattern.test(text);
};
/** Text ohne Zierzeichen (aria-hidden), wie ihn Vorleseprogramme als Namen nehmen. */
const spoken = (el: Element) => {
  const copy = el.cloneNode(true) as Element;
  copy.querySelectorAll('[aria-hidden="true"]').forEach((n) => n.remove());
  return copy.textContent ?? '';
};

/** `width`: ab 1024 px baut die App die Computeransicht (lib/useWide), sonst die für das Handy. */
export async function openApp(path: string, { width = 390 } = {}): Promise<OpenApp> {
  (window as unknown as { happyDOM: { setViewport: (v: { width: number; height: number }) => void } }).happyDOM.setViewport({ width, height: 844 });
  document.body.innerHTML = '<div id="app"></div>';
  const app = createApp(AppRoot);
  const pinia = createPinia();
  app.use(pinia);
  setActivePinia(pinia);
  await initStorage();
  useAuthStore().setAuthenticated(true);
  await useMeStore().load();
  const router = createRouter({ history: createMemoryHistory(), routes });
  app.use(router);
  await router.push(path);
  await router.isReady();
  const root = document.getElementById('app')!;
  app.mount(root);
  await settle();

  const text = () => document.body.textContent?.replace(/\s+/g, ' ') ?? '';
  const see = async (t: string | RegExp, timeoutMs = 2000) => {
    const start = Date.now();
    while (!(typeof t === 'string' ? text().includes(t) : t.test(text()))) {
      if (Date.now() - start > timeoutMs) throw new Error(`Nicht gefunden: ${t}\n--- Seite ---\n${text().slice(0, 1500)}`);
      await settle(30);
    }
  };
  const button = (name: string | RegExp) => {
    const all = [...document.querySelectorAll<HTMLButtonElement>('button, a[role="button"]')];
    const hit = all.find((b) => matches(b.textContent ?? '', name) || matches(spoken(b), name) || matches(b.getAttribute('aria-label') ?? '', name));
    if (!hit) throw new Error(`Knopf fehlt: ${name}\nVorhanden: ${all.map((b) => (b.textContent ?? '').trim() || b.getAttribute('aria-label')).join(' | ')}`);
    return hit;
  };
  const click = async (name: string | RegExp) => {
    button(name).click();
    await settle();
  };
  /** Text des Labels ohne eingebettete Felder (sonst stünden z. B. alle Optionen einer Auswahl darin). */
  const labelText = (f: Element) => {
    const label = (f as HTMLInputElement).labels?.[0];
    if (!label) return '';
    const copy = label.cloneNode(true) as HTMLElement;
    copy.querySelectorAll('select, input, textarea, option').forEach((n) => n.remove());
    return copy.textContent?.trim() ?? '';
  };
  const labelOf = (f: Element) =>
    [labelText(f), f.getAttribute('aria-label'), (f as HTMLInputElement).placeholder]
      .filter(Boolean).join(' | ').replace(/\s+/g, ' ');
  const field = <T extends HTMLElement = HTMLInputElement>(label: string | RegExp): T => {
    const all = [...document.querySelectorAll('input, textarea, select')];
    const hit = all.find((f) => {
      const l = labelOf(f);
      return typeof label === 'string' ? l.includes(label) : label.test(l);
    });
    if (!hit) throw new Error(`Feld fehlt: ${label}\nVorhanden: ${all.map(labelOf).join(' || ')}`);
    return hit as T;
  };
  const type = async (label: string | RegExp, value: string) => {
    const f = field<HTMLInputElement>(label);
    f.value = value;
    f.dispatchEvent(new Event('input', { bubbles: true }));
    f.dispatchEvent(new Event('change', { bubbles: true }));
    await settle(20);
  };
  const select = async (label: string | RegExp, value: string) => {
    const f = field<HTMLSelectElement>(label);
    f.value = value;
    f.dispatchEvent(new Event('change', { bubbles: true }));
    await settle(20);
  };
  const pickDay = async (title: string, iso: string) => {
    const spokenDay = parseIsoDate(iso).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
    const day = () => document.querySelector<HTMLButtonElement>(`button[aria-label^="${spokenDay}"]:not([disabled])`);
    await click(new RegExp(`^${title}: `));
    for (let i = 0; i < 24 && !day(); i++) await click('Nächster Monat');
    if (!day()) throw new Error(`Tag fehlt: ${spokenDay}`);
    day()!.click();
    await settle();
  };
  const errorAt = (id: string) => document.getElementById(`${id}-error`)?.textContent?.trim() ?? null;
  const formMessage = () => document.querySelector('.form-foot [role="alert"]')?.textContent?.trim() ?? null;
  const hasButton = (name: string | RegExp) => {
    try { button(name); return true; } catch { return false; }
  };
  const link = async (name: string | RegExp) => {
    const all = [...document.querySelectorAll<HTMLAnchorElement>('a')];
    const hit = all.find((a) => matches(a.textContent ?? '', name) || matches(a.getAttribute('aria-label') ?? '', name));
    if (!hit) throw new Error(`Link fehlt: ${name}\nVorhanden: ${all.map((a) => (a.textContent ?? '').trim()).join(' | ')}`);
    const before = router.currentRoute.value.fullPath;
    hit.click();
    // Seiten werden nachgeladen: warten, bis die Navigation wirklich abgeschlossen ist
    await until(() => router.currentRoute.value.fullPath !== before, `Navigation über Link ${name}`);
    await settle();
  };
  const submit = async () => {
    const forms = [...document.querySelectorAll('form')];
    const form = forms[forms.length - 1];
    if (!form) throw new Error('Kein Formular offen');
    const btn = form.querySelector<HTMLButtonElement>('button[type="submit"]');
    if (btn && !btn.disabled) btn.click();
    else form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await settle(250);
  };
  const go = async (p: string) => {
    await router.push(p);
    await settle();
  };
  return { app, router, root, text, see, button, click, type, select, pickDay, field, errorAt, formMessage, hasButton, link, submit, go, close: () => app.unmount() };
}
