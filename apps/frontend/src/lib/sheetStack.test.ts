import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Router } from 'vue-router';

type State = Record<string, unknown> | null;

/** Verlauf wie im Browser: „zurück“ wirkt erst später und meldet sich dann mit popstate. */
function fakeWindow() {
  const listeners: ((e: PopStateEvent) => void)[] = [];
  const entries: { url: string; state: State }[] = [{ url: '/', state: { position: 0 } }];
  let index = 0;
  const go = (delta: number) => setTimeout(() => {
    if (!entries[index + delta]) return;
    index += delta;
    let stopped = false;
    const event = { state: entries[index].state, stopImmediatePropagation: () => { stopped = true; } } as unknown as PopStateEvent;
    listeners.forEach((l) => l(event));
    if (!stopped) win.routerSaw.push(entries[index].url);
  }, 5);
  const win = {
    routerSaw: [] as string[],
    entries,
    here: () => entries[index].url,
    location: { get href() { return entries[index].url; } },
    history: {
      get state() { return entries[index].state; },
      pushState: (state: State, _: string, url?: string) => {
        entries.splice(index + 1, entries.length, { url: url ?? entries[index].url, state });
        index++;
      },
      back: () => go(-1),
      forward: () => go(1),
    },
    addEventListener: (_: string, l: (e: PopStateEvent) => void) => listeners.push(l),
  };
  return win;
}

function fakeRouter(win: ReturnType<typeof fakeWindow>) {
  const before: (() => Promise<unknown>)[] = [];
  const after: (() => void)[] = [];
  const router = { beforeEach: (f: () => Promise<unknown>) => before.push(f), afterEach: (f: () => void) => after.push(f), onError: () => undefined };
  const push = async (url: string) => {
    for (const f of before) await f();
    win.history.pushState({}, '', url);
    after.forEach((f) => f());
  };
  return { router: router as unknown as Router, push };
}

describe('Zurück-Taste bei offenen Dialogen', () => {
  let win: ReturnType<typeof fakeWindow>;
  let nav: ReturnType<typeof fakeRouter>;
  let stack: typeof import('./sheetStack');
  const wait = () => vi.advanceTimersByTimeAsync(50);

  beforeEach(async () => {
    vi.useFakeTimers();
    vi.resetModules();
    win = fakeWindow();
    vi.stubGlobal('window', win);
    stack = await import('./sheetStack');
    nav = fakeRouter(win);
    stack.listenForBack();
    stack.installSheetHistory(nav.router);
  });
  afterEach(() => { vi.unstubAllGlobals(); vi.useRealTimers(); });

  /** Dialog, der sich bei „zurück“ schließt. */
  function sheet() {
    const id = Symbol('test');
    const back = vi.fn(() => stack.popSheet(id));
    stack.pushSheet(id, back);
    return { id, back, close: () => stack.popSheet(id) };
  }

  it('schließt nur den Dialog, die Seite bleibt', async () => {
    const s = sheet();
    await wait();
    expect(win.entries).toHaveLength(2);
    win.history.back();
    await wait();
    expect(s.back).toHaveBeenCalledOnce();
    expect(win.here()).toBe('/');
    expect(win.history.state).toEqual({ position: 0 });
    expect(win.routerSaw).toEqual([]);
  });

  it('räumt den Eintrag beim Schließen über den Knopf weg', async () => {
    const s = sheet();
    await wait();
    s.close();
    await wait();
    expect(s.back).not.toHaveBeenCalled();
    expect(win.history.state).toEqual({ position: 0 });
  });

  it('schließt bei zwei Dialogen übereinander erst den oberen, dann den unteren', async () => {
    const form = sheet();
    await wait();
    const calendar = sheet();
    await wait();
    win.history.back();
    await wait();
    expect(calendar.back).toHaveBeenCalledOnce();
    expect(form.back).not.toHaveBeenCalled();
    win.history.back();
    await wait();
    expect(form.back).toHaveBeenCalledOnce();
    expect(win.history.state).toEqual({ position: 0 });
  });

  it('fängt „zurück“ erneut ab, wenn der Dialog wegen der Rückfrage offen bleibt', async () => {
    const back = vi.fn();
    stack.pushSheet(Symbol('ungespeichert'), back);
    await wait();
    win.history.back();
    await wait();
    win.history.back();
    await wait();
    expect(back).toHaveBeenCalledTimes(2);
    expect(win.routerSaw).toEqual([]);
  });

  it('lässt beim Wechsel zu einem anderen Dialog den neuen offen', async () => {
    const menu = sheet();
    await wait();
    menu.close();
    const edit = sheet();
    await wait();
    expect(edit.back).not.toHaveBeenCalled();
    expect(win.entries).toHaveLength(2);
  });

  it('hinterlässt beim Wechsel auf eine andere Seite keinen Zwischenschritt', async () => {
    const s = sheet();
    await wait();
    s.close();
    const pushed = nav.push('/trips/neu');
    await wait();
    await pushed;
    await wait();
    expect(win.entries.map((e) => e.url)).toEqual(['/', '/trips/neu']);
    win.history.back();
    await wait();
    expect(win.routerSaw).toEqual(['/']);
  });

  it('überspringt mit „vorwärts“ den Eintrag eines geschlossenen Dialogs', async () => {
    const s = sheet();
    await wait();
    s.close();
    await wait();
    win.history.forward();
    await wait();
    expect(win.history.state).toEqual({ position: 0 });
  });

  it('macht weiter, auch wenn der Browser das Zurückgehen nicht meldet', async () => {
    const s = sheet();
    await wait();
    s.close();
    win.history.back = () => undefined as never;
    const pushed = nav.push('/kalender');
    await vi.advanceTimersByTimeAsync(1100);
    await pushed;
    expect(win.here()).toBe('/kalender');
  });
});
