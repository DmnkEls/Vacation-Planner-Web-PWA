// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick } from 'vue';
import { api, type DirectRideDto, type DirectRidesDto } from '../api/client';
import TransferOptions from './TransferOptions.vue';

const ride = (leave: string, arrive: string): DirectRideDto => ({
  mode: 'BUS', line: '25', headsign: 'Strand', leaveAt: `2099-05-14T${leave}:00`, boardAt: `2099-05-14T${leave}:00`, boardStop: 'Halt B',
  alightStop: 'Carrer del Mar', alightAt: `2099-05-14T${arrive}:00`, arriveAt: `2099-05-14T${arrive}:00`, walkMinutes: 6,
});
const answer = (status: DirectRidesDto['status'], rides: DirectRideDto[] = [], comparedDay: string | null = null): DirectRidesDto => ({
  status, rides, comparedDay, windowStart: '2099-05-14T09:20:00', windowEnd: '2099-05-14T13:20:00', fetchedAt: '2099-04-20T10:00:00Z',
});
const flush = async () => { await new Promise((r) => setTimeout(r, 0)); await nextTick(); };

async function mount(found: DirectRidesDto | Error, props: { at?: string; arriveBy?: boolean } = {}) {
  vi.spyOn(api, 'transferOptions').mockResolvedValue([
    { mode: 'TAXI', minutes: 25, meters: 4000, note: 'Fahrzeit ohne Verkehr und Wartezeit.', mapsUrl: 'https://www.google.com/maps/dir/' },
    { mode: 'TRANSIT', minutes: 50, meters: 4000, note: 'Grobe Schätzung.', mapsUrl: 'https://www.google.com/maps/dir/' },
  ]);
  const direct = vi.spyOn(api, 'directRides');
  if (found instanceof Error) direct.mockRejectedValue(found); else direct.mockResolvedValue(found);
  const host = document.createElement('div');
  document.body.appendChild(host);
  createApp({ render: () => h(TransferOptions, { fromLat: 38.7, fromLon: -9.1, toLat: 38.71, toLon: -9.13, toName: 'Casa Azul', at: '2099-05-14T08:35', flight: true, ...props }) }).mount(host);
  await flush();
  return { host, direct };
}

describe('TransferOptions', () => {
  afterEach(() => { vi.restoreAllMocks(); document.body.innerHTML = ''; });

  it('zeigt Direktfahrten ab dem Ausgang, Taxi und den Weg mit Umstieg', async () => {
    const { host, direct } = await mount(answer('OK', [ride('09:32', '10:14'), ride('10:02', '10:44')]));
    expect(direct.mock.calls[0].slice(2)).toEqual(['2099-05-14T09:20', false, true]);
    expect(host.textContent).toContain('45 Min. nach der Landung');
    expect(host.textContent).toContain('09:32 – 10:14');
    expect(host.textContent).toContain('Bus 25 Richtung Strand');
    expect(host.textContent!.match(/Einsteigen/g)).toHaveLength(1);
    expect(host.textContent).toContain('Taxi · ca. 25 Min.');
    expect(host.textContent).toContain('Mit Umstieg');
    expect(host.textContent).toContain('Quelle: Transitland');
    expect(host.textContent).not.toContain('€');
  });

  it('sucht nach einer geänderten Uhrzeit neu', async () => {
    const { host, direct } = await mount(answer('OK', [ride('09:32', '10:14')]));
    [...host.querySelectorAll('button')].find((b) => b.textContent!.includes('ändern'))!.click();
    await nextTick();
    const input = host.querySelector<HTMLInputElement>('input[type=time]')!;
    input.value = '09:50';
    input.dispatchEvent(new Event('input'));
    host.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await flush();
    expect(direct.mock.calls[1][2]).toBe('2099-05-14T09:50');
    expect(host.textContent).toContain('1 Std. 15 Min. nach der Landung');
  });

  it('rechnet zum Flughafen rückwärts', async () => {
    const { host, direct } = await mount(answer('OK', [ride('17:22', '18:04'), ride('16:52', '17:34')]), { at: '2099-05-21T20:10', arriveBy: true });
    expect(direct.mock.calls[0].slice(2)).toEqual(['2099-05-21T18:10', true, true]);
    expect(host.textContent).toContain('2 Std. vor dem Abflug');
    expect(host.textContent).toContain('Spätestens so');
    expect(host.textContent).toContain('Eine Fahrt früher als Reserve');
    expect(host.textContent).toContain('Losfahren um 17:45');
  });

  it('nennt Vergleichstag, leere Stunden und fehlende Linie', async () => {
    expect((await mount(answer('OK', [ride('09:32', '10:14')], '2099-04-24'))).host.textContent).toContain('noch nicht da');
    expect((await mount(answer('NONE_IN_WINDOW'))).host.textContent).toContain('Keine Direktfahrt zwischen 09:20 und 13:20 gefunden');
    const none = (await mount(answer('NO_LINE'))).host.textContent;
    expect(none).toContain('Keine direkte Fahrt gefunden');
    expect(none).toContain('Bus oder Bahn · ca. 50 Min.');
  });

  it('bleibt ohne Fahrplan bei den Schätzungen und fragt für vergangene Reisen nichts ab', async () => {
    for (const found of [answer('UNAVAILABLE'), new Error('offline')]) {
      const text = (await mount(found)).host.textContent;
      expect(text).toContain('Taxi · ca. 25 Min. nach Casa Azul');
      expect(text).toContain('Fahrzeit ohne Verkehr und Wartezeit.');
      expect(text).not.toContain('Transitland');
    }
    vi.restoreAllMocks();
    expect((await mount(answer('OK'), { at: '2020-05-14T08:35' })).direct).not.toHaveBeenCalled();
  });
});
