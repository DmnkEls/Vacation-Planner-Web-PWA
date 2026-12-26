// @vitest-environment node
// Der Push-Teil des Service Workers (`public/sw-push.js`) ist bewusst ein eigenes, statisches Skript: der Rest des
// Workers wird beim Bauen erzeugt. Hier läuft das Skript wie in einem Worker gegen nachgebaute `push`- und Klick-Ereignisse.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { runInNewContext } from 'node:vm';
import { beforeEach, describe, expect, it, vi } from 'vitest';

type Listener = (event: Record<string, unknown>) => void;

interface Worker {
  listeners: Record<string, Listener>;
  show: ReturnType<typeof vi.fn>;
  matchAll: ReturnType<typeof vi.fn>;
  openWindow: ReturnType<typeof vi.fn>;
}

function startWorker(): Worker {
  const listeners: Record<string, Listener> = {};
  const show = vi.fn().mockResolvedValue(undefined);
  const matchAll = vi.fn().mockResolvedValue([] as unknown[]);
  const openWindow = vi.fn().mockResolvedValue(undefined);
  const self = {
    addEventListener: (type: string, fn: Listener) => {
      listeners[type] = fn;
    },
    registration: { showNotification: show },
    clients: { matchAll, openWindow },
  };
  const source = readFileSync(resolve(__dirname, '../../public/sw-push.js'), 'utf8');
  runInNewContext(source, { self });
  return { listeners, show, matchAll, openWindow };
}

/** Ereignis nachgebaut: `waitUntil` merkt sich die Arbeit, damit der Test auf sie warten kann. */
function event(data: { payload?: unknown; notification?: Record<string, unknown> }) {
  const waited: Promise<unknown>[] = [];
  return {
    data: data.payload,
    notification: data.notification,
    waitUntil: (work: Promise<unknown>) => {
      waited.push(work);
    },
    settled: () => Promise.all(waited),
  };
}

function pushEvent(payload: unknown) {
  return event({ payload: payload === undefined ? undefined : { json: () => payload } });
}

describe('Service Worker: Push-Mitteilungen (#28)', () => {
  let worker: Worker;
  beforeEach(() => {
    worker = startWorker();
  });

  it('zeigt Titel, Text und Ziel der entschlüsselten Nachricht und hält den Worker bis dahin wach', async () => {
    const e = pushEvent({ title: 'Zahlung fällig', body: 'Hotel Rom fällig in 3 Tagen', tag: 'deadline-t1', url: '/trips/t1' });
    worker.listeners.push(e as never);
    await e.settled();
    expect(worker.show).toHaveBeenCalledWith('Zahlung fällig', {
      body: 'Hotel Rom fällig in 3 Tagen', tag: 'deadline-t1', icon: '/app-192.png', badge: '/badge-96.png', data: { url: '/trips/t1' },
    });
  });

  it('ein Ziel außerhalb der App wird durch die Startseite ersetzt, ein kaputter Text durch die Standardwerte', async () => {
    const outside = pushEvent({ title: 'Zahlung fällig', body: 'Hotel Rom', url: 'https://boes.example/trips/t1' });
    worker.listeners.push(outside as never);
    await outside.settled();
    expect(worker.show).toHaveBeenCalledWith('Zahlung fällig', {
      body: 'Hotel Rom', tag: 'vacation-planner', icon: '/app-192.png', badge: '/badge-96.png', data: { url: '/' },
    });

    const broken = event({ payload: { json: () => { throw new SyntaxError('kein JSON'); } } });
    worker.listeners.push(broken as never);
    await broken.settled();
    expect(worker.show).toHaveBeenLastCalledWith('Vacation Planner', {
      body: '', tag: 'vacation-planner', icon: '/app-192.png', badge: '/badge-96.png', data: { url: '/' },
    });
  });

  it('ohne Daten gibt es die Mitteilung mit Standardwerten', async () => {
    const e = pushEvent(undefined);
    worker.listeners.push(e as never);
    await e.settled();
    expect(worker.show).toHaveBeenCalledWith('Vacation Planner', {
      body: '', tag: 'vacation-planner', icon: '/app-192.png', badge: '/badge-96.png', data: { url: '/' },
    });
  });

  it('ein Klick schließt die Mitteilung und bringt ein offenes Fenster zur Reise', async () => {
    const navigate = vi.fn().mockResolvedValue(undefined);
    const focus = vi.fn().mockResolvedValue(undefined);
    worker.matchAll.mockResolvedValue([{ navigate, focus }]);
    const close = vi.fn();
    const e = event({ notification: { close, data: { url: '/trips/t1' } } });
    worker.listeners.notificationclick(e as never);
    await e.settled();
    expect(close).toHaveBeenCalled();
    expect(worker.matchAll).toHaveBeenCalledWith({ type: 'window', includeUncontrolled: true });
    expect(navigate).toHaveBeenCalledWith('/trips/t1');
    expect(focus).toHaveBeenCalledTimes(1);
    expect(worker.openWindow).not.toHaveBeenCalled();
  });

  it('ist kein Fenster offen, wird die Reise neu geöffnet – auch ohne Ziel in der Mitteilung', async () => {
    const close = vi.fn();
    const e = event({ notification: { close, data: undefined } });
    worker.listeners.notificationclick(e as never);
    await e.settled();
    expect(worker.openWindow).toHaveBeenCalledWith('/');
  });
});
