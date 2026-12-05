import { describe, expect, it } from 'vitest';
import { createOfflineClient, OfflineUnavailableError, type HttpResult, type KeyValueStorage, type Send } from './offline';

function memoryStorage(): KeyValueStorage {
  const m = new Map<string, string>();
  return {
    getItem: (k) => m.get(k) ?? null,
    setItem: (k, v) => void m.set(k, v),
    removeItem: (k) => void m.delete(k),
    key: (i) => [...m.keys()][i] ?? null,
    get length() { return m.size; },
  };
}

interface Call { method: string; path: string; body: unknown; key?: string }
type Handler = (c: Call) => HttpResult | 'network';

/** Test-Umgebung mit schaltbarem Netz: `net.up = false` simuliert Offline. */
function setup(handler: Handler, opts: { session?: { ready: boolean } } = {}) {
  const net = { up: true };
  const session = opts.session ?? { ready: true };
  const calls: Call[] = [];
  let n = 0;
  const send: Send = async (method, path, body, headers) => {
    const call = { method, path, body, key: headers['Idempotency-Key'] };
    calls.push(call);
    if (!net.up) throw new TypeError('Failed to fetch');
    const r = handler(call);
    if (r === 'network') throw new TypeError('Failed to fetch');
    return r;
  };
  const client = createOfflineClient({
    send, storage: memoryStorage(), isOnline: () => session.ready, newId: () => `op${++n}`, today: () => '2026-11-26',
  });
  return { client, calls, net };
}

const PACKING = '/api/v1/trips/t1/packing';
const list = (items: unknown[]): HttpResult => ({ status: 200, data: items });

describe('Lese-Cache', () => {
  it('liefert bei Netzfehler den zuletzt geladenen Stand', async () => {
    const { client, net } = setup(() => list([{ id: 'a', text: 'Pass', checked: false }]));
    expect(await client.request('GET', PACKING)).toHaveLength(1);
    net.up = false;
    expect(await client.request('GET', PACKING)).toHaveLength(1);
    expect(client.online.value).toBe(false);
  });

  it('meldet verständlich, wenn offline nichts geladen war', async () => {
    const { client, net } = setup(() => list([]));
    net.up = false;
    await expect(client.request('GET', PACKING)).rejects.toThrow(/offline/i);
  });
});

describe('Änderungen offline', () => {
  it('legt sie in die Warteschlange und rechnet sie lokal ein', async () => {
    const { client, net } = setup(() => list([{ id: 'a', text: 'Pass', checked: false }]));
    await client.request('GET', PACKING);
    net.up = false;

    const item = await client.request<{ id: string }>('POST', PACKING, { text: 'Zelt' });
    expect(item.id).toBe('tmp-op1');
    expect(client.pending.value).toHaveLength(1);

    const items = await client.request<{ text: string }[]>('GET', PACKING);
    expect(items.map((i) => i.text)).toEqual(['Pass', 'Zelt']);
  });

  it('sendet in Reihenfolge mit Idempotency-Key und ersetzt Platzhalter-IDs', async () => {
    const { client, calls, net } = setup((c) => {
      if (c.method === 'POST' && c.path === PACKING) return { status: 201, data: { id: 'real-1', text: 'Zelt', checked: false } };
      if (c.method === 'GET') return list([]);
      return { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', PACKING, { text: 'Zelt' }); // Platzhalter tmp-op1
    await client.request('POST', `${PACKING}/tmp-op1/toggle`); // Änderung am Platzhalter
    expect(client.pending.value).toHaveLength(2);

    net.up = true;
    calls.length = 0;
    await client.flush();

    expect(calls.map((c) => c.path)).toEqual([PACKING, `${PACKING}/real-1/toggle`]);
    expect(calls[0].key).toBe('op1');
    expect(client.pending.value).toHaveLength(0);
  });

  it('verschiebt dauerhaft abgelehnte Änderungen in die Fehlerliste', async () => {
    let reject = false;
    const { client, net } = setup((c) => {
      if (c.method === 'GET') return list([{ id: 'a', text: 'Pass', checked: false }]);
      return reject ? { status: 403, data: { detail: 'Nicht erlaubt' } } : { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    net.up = true;
    reject = true;
    await client.flush();

    expect(client.pending.value).toHaveLength(0);
    expect(client.failed.value).toHaveLength(1);
    expect(client.failed.value[0].error).toBe('Nicht erlaubt');
    expect(client.failed.value[0].label).toBe('Packlisteneintrag abhaken');
  });

  it('behandelt „bereits übernommen" (Replay) als Erfolg', async () => {
    const { client, net } = setup((c) =>
      c.method === 'GET' ? list([{ id: 'a', text: 'Pass', checked: false }]) : { status: 409, data: null, replay: true });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    net.up = true;
    await client.flush();
    expect(client.pending.value).toHaveLength(0);
    expect(client.failed.value).toHaveLength(0);
  });

  it('übernimmt bei einer Wiederholung die ursprüngliche Antwort samt echter ID (#74)', async () => {
    const { client, calls, net } = setup((c) => {
      if (c.method === 'GET') return list([]);
      if (c.method === 'POST' && c.path === PACKING) return { status: 201, data: { id: 'real-1', text: 'Zelt', checked: false }, replay: true };
      return { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', PACKING, { text: 'Zelt' });
    await client.request('POST', `${PACKING}/tmp-op1/toggle`);
    net.up = true;
    calls.length = 0;
    await client.flush();
    expect(calls.map((c) => c.path)).toEqual([PACKING, `${PACKING}/real-1/toggle`]);
    expect(client.failed.value).toHaveLength(0);
  });

  it('wartet, solange der Server dieselbe Änderung noch verarbeitet (409 mit Retry-After, #74)', async () => {
    let busy = true;
    const { client, net } = setup((c) => {
      if (c.method === 'GET') return list([{ id: 'a', text: 'Pass', checked: false }]);
      return busy ? { status: 409, data: { title: 'Wird gerade verarbeitet' }, retryAfter: 2 } : { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    net.up = true;
    await client.flush();
    expect(client.pending.value).toHaveLength(1);
    expect(client.failed.value).toHaveLength(0);
    busy = false;
    await client.flush();
    expect(client.pending.value).toHaveLength(0);
  });

  it('ersetzt Platzhalter-IDs auch im Body späterer Änderungen', async () => {
    const { client, calls, net } = setup((c) => {
      if (c.method === 'GET') return c.path === PACKING ? list([]) : { status: 200, data: { id: 't1', title: 'a' } };
      if (c.method === 'POST' && c.path === PACKING) return { status: 201, data: { id: 'real-1' } };
      return { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    await client.request('GET', '/api/v1/trips/t1');
    net.up = false;
    await client.request('POST', PACKING, { text: 'Zelt' });
    await client.request('PUT', '/api/v1/trips/t1', { title: 'x', note: 'tmp-op1' });
    net.up = true;
    calls.length = 0;
    await client.flush();
    expect(calls[1].body).toEqual({ title: 'x', note: 'real-1' });
  });

  it('sendet nichts ohne gültige Sitzung (Offline-Start, #73)', async () => {
    const session = { ready: true };
    const { client, calls, net } = setup(() => list([{ id: 'a', text: 'Pass', checked: false }]), { session });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    session.ready = false;
    net.up = true;
    calls.length = 0;
    await client.flush();
    expect(calls).toHaveLength(0);
    expect(client.pending.value).toHaveLength(1);
    expect(await client.request('GET', PACKING)).toHaveLength(1); // liest weiter aus dem Cache
    expect(calls).toHaveLength(0);
  });

  it('behält Änderungen bei Serverfehler (5xx) für einen späteren Versuch', async () => {
    let down = false;
    const { client, net } = setup((c) =>
      c.method === 'GET' ? list([{ id: 'a', text: 'Pass', checked: false }]) : down ? { status: 503, data: null } : { status: 200, data: {} });
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    net.up = true;
    down = true;
    await client.flush();
    expect(client.pending.value).toHaveLength(1);
    down = false;
    await client.flush();
    expect(client.pending.value).toHaveLength(0);
  });

  it('legt Aktivitäten offline an, bearbeitet und löscht sie (#76)', async () => {
    const ACT = '/api/v1/trips/t1/activities';
    const { client, net } = setup(() => list([{ id: 'a1', tripId: 't1', title: 'Surfkurs', position: 0, tripCurrency: 'EUR', amount: null, amountInTripCurrency: null }]));
    await client.request('GET', ACT);
    net.up = false;
    const created = await client.request<Record<string, unknown>>('POST', ACT, { title: 'Bootstour', date: '2027-02-05', amount: 40, currency: 'GBP', exchangeRate: 1.17 });
    expect(created).toMatchObject({ id: 'tmp-op1', tripId: 't1', title: 'Bootstour', position: 1, tripCurrency: 'EUR', amountInTripCurrency: 46.8 });
    await client.request('PUT', `${ACT}/a1`, { title: 'Surfkurs (2 h)', amount: null });
    await client.request('DELETE', `${ACT}/tmp-op1`);
    const listed = await client.request<Record<string, unknown>[]>('GET', ACT);
    expect(listed).toHaveLength(1);
    expect(listed[0]).toMatchObject({ id: 'a1', title: 'Surfkurs (2 h)', position: 0 });
    expect(client.pending.value).toHaveLength(3);
  });

  it('legt Strecken offline an – Tage aus den Zeitpunkten, Kosten als Objekt, nach Abfahrt sortiert (#76)', async () => {
    const ROUTES = '/api/v1/trips/t1/routes';
    const { client, net } = setup(() => list([{ id: 'r1', departureAt: '2027-02-04T09:30:00+01:00', arrivalAt: '2027-02-04T12:05:00+00:00', departureDay: '2027-02-04', arrivalDay: '2027-02-04', cost: null }]));
    await client.request('GET', ROUTES);
    net.up = false;
    await client.request('POST', ROUTES, { mode: 'TRAIN', departureAt: '2027-02-03T22:10:00+01:00', arrivalAt: '2027-02-04T07:40:00+01:00', amount: 89.9, currency: 'EUR', exchangeRate: 1 });
    const listed = await client.request<Record<string, unknown>[]>('GET', ROUTES);
    expect(listed.map((r) => r.id)).toEqual(['tmp-op1', 'r1']);
    expect(listed[0]).toMatchObject({ departureDay: '2027-02-03', arrivalDay: '2027-02-04', cost: { amount: 89.9, currency: 'EUR', exchangeRate: 1, amountInTripCurrency: 89.9 } });
    expect(listed[0]).not.toHaveProperty('amount');
  });

  it('merkt sich online Angelegtes, damit es sich danach offline ändern lässt (#81)', async () => {
    const { client, calls, net } = setup((c) => {
      if (c.method === 'GET') return list([]);
      if (c.method === 'POST' && c.path === PACKING) return { status: 201, data: { id: 'srv-1', text: 'Zelt', checked: false, position: 0 } };
      return { status: 200, data: {} };
    });
    await client.request('GET', PACKING);
    await client.request('POST', PACKING, { text: 'Zelt' }); // online
    net.up = false;
    await client.request('POST', `${PACKING}/srv-1/toggle`); // offline: muss den Eintrag im Cache finden
    const listed = await client.request<{ id: string; checked: boolean }[]>('GET', PACKING);
    expect(listed).toEqual([expect.objectContaining({ id: 'srv-1', checked: true })]);
    net.up = true;
    calls.length = 0;
    await client.flush();
    expect(calls.map((c) => c.path)).toEqual([`${PACKING}/srv-1/toggle`]);
  });

  it('legt Unterkunfts-Optionen offline an und rechnet Preise wie der Server (#76)', async () => {
    const OPT = '/api/v1/trips/t1/accommodation-options';
    const { client, net } = setup(() => list([{ id: 'o1', tripCurrency: 'EUR', position: 0, name: 'Hotel A' }]));
    await client.request('GET', OPT);
    net.up = false;
    const perNight = await client.request<Record<string, unknown>>('POST', OPT, { name: 'Ryokan', amount: 120, priceUnit: 'PER_NIGHT', nights: 3, currency: 'JPY', exchangeRate: 0.0062 });
    expect(perNight).toMatchObject({ id: 'tmp-op1', status: 'WATCHING', position: 1, priceTotal: 360, pricePerNight: 120, priceTotalInTripCurrency: 2.23, pricePerNightInTripCurrency: 0.74, currency: 'JPY' });
    const total = await client.request<Record<string, unknown>>('PUT', `${OPT}/o1`, { name: 'Hotel A', amount: 500, nights: 3 });
    expect(total).toMatchObject({ priceTotal: 500, pricePerNight: 166.67, priceTotalInTripCurrency: 500, exchangeRate: 1, priceUnit: 'TOTAL' });
    // Fremdwährung ohne Kurs: lehnt der Server ab – offline nicht vormerken
    await expect(client.request('POST', OPT, { name: 'X', amount: 10, currency: 'USD' })).rejects.toThrow('Internetverbindung');
  });

  it('wirft offline für Aktionen ohne lokale Entsprechung', async () => {
    const { client, net } = setup(() => list([]));
    net.up = false;
    await expect(client.request('POST', '/api/v1/trips', { title: 'x' })).rejects.toBeInstanceOf(OfflineUnavailableError);
  });

  it('hängt eine geladene Vorlage offline an – nur fehlende Einträge, fortlaufende Position (#50)', async () => {
    const templates = [
      { id: 'tpl1', name: 'Camping', items: [{ id: 'i1', text: 'Pass', position: 0 }, { id: 'i2', text: 'Sonnencreme', position: 1 }] },
    ];
    const { client, calls, net } = setup((c) => (c.path === '/api/v1/packing/templates' ? { status: 200, data: templates } : list([])));
    await client.request('GET', '/api/v1/packing/templates');
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', PACKING, { text: 'pass' }); // steht schon da – großgeschrieben wie in der Vorlage

    const created = await client.request<{ text: string; position: number }[]>('POST', `${PACKING}/templates/tpl1`);

    expect(created).toEqual([expect.objectContaining({ text: 'Sonnencreme', checked: false, position: 1 })]);
    const cached = await client.request<{ text: string; position: number }[]>('GET', PACKING);
    expect(cached.map((i) => [i.text, i.position])).toEqual([['pass', 0], ['Sonnencreme', 1]]);
    expect(client.pending.value.map((op) => op.label)).toEqual(['Packlisteneintrag „pass“ hinzufügen', 'Vorlage an die Packliste anhängen']);

    // Wieder online: der Server entscheidet neu („Pass“ ist dort vielleicht schon) – seine Antwort ersetzt den Cache beim nächsten Laden
    net.up = true;
    const before = calls.length;
    await client.flush();
    expect(calls.slice(before).filter((c) => c.method !== 'GET').map((c) => c.path)).toEqual([PACKING, `${PACKING}/templates/tpl1`]);
    expect(client.pending.value).toHaveLength(0);
  });

  it('Vorlagen anlegen oder pflegen braucht eine Verbindung – mit klarem Hinweis (#50)', async () => {
    const { client, net } = setup(() => list([]));
    net.up = false;
    await expect(client.request('POST', '/api/v1/packing/templates', { name: 'Camping' })).rejects.toBeInstanceOf(OfflineUnavailableError);
    await expect(client.request('POST', `${PACKING}/templates`, { name: 'Kopie' })).rejects.toBeInstanceOf(OfflineUnavailableError);
    expect(client.pending.value).toHaveLength(0);
  });

  it('löscht beim Abmelden Cache und Warteschlange', async () => {
    const { client, net } = setup(() => list([{ id: 'a', text: 'Pass', checked: false }]));
    await client.request('GET', PACKING);
    net.up = false;
    await client.request('POST', `${PACKING}/a/toggle`);
    client.clear();
    expect(client.pending.value).toHaveLength(0);
    await expect(client.request('GET', PACKING)).rejects.toThrow(/offline/i);
  });
});

describe('Online-Zustand', () => {
  it('eine Antwort, die beim Netzausfall noch unterwegs war, schaltet nicht wieder auf online', async () => {
    const session = { ready: true };
    let release: (r: HttpResult) => void = () => {};
    const client = createOfflineClient({
      send: () => new Promise<HttpResult>((resolve) => { release = resolve; }),
      storage: memoryStorage(), isOnline: () => session.ready, newId: () => 'op1', today: () => '2026-11-26',
    });
    const pendingGet = client.request('GET', PACKING);
    session.ready = false;
    client.setOnline(false);
    release(list([]));
    await pendingGet;
    expect(client.online.value).toBe(false);
  });
});
