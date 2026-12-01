// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import RestaurantList from './RestaurantList.vue';
import { api, type RestaurantDto, type RestaurantItemDto } from '../api/client';

const SOURCE = {
  id: 'openstreetmap', name: 'OpenStreetMap', attribution: '© OpenStreetMap-Mitwirkende', license: 'ODbL',
  url: 'https://www.openstreetmap.org/copyright',
};
const item = (over: Partial<RestaurantItemDto>): RestaurantItemDto => ({
  id: 'node/1', name: 'O Sapo Gordo', kind: 'RESTAURANT', kindLabel: 'Restaurant', cuisines: ['portuguese', 'seafood'],
  cuisineLabel: 'portugiesisch, Meeresfrüchte', distanceM: 72, openingHours: 'Mo-Su 12:00-22:00', openNow: true,
  mapUrl: 'https://www.openstreetmap.org/node/1', latitude: 37.1187, longitude: -8.5186, address: 'Rua do Porto 12', ...over,
});
const ready = (items: RestaurantItemDto[], over: Partial<RestaurantDto> = {}): RestaurantDto => ({
  status: 'ready', stale: false, refreshing: false, latitude: 37.1187, longitude: -8.5186, radiusM: 1000,
  fetchedAt: '2026-11-27T12:30:00Z', zone: 'Europe/Lisbon', localTime: '12:30', total: items.length, items, source: SOURCE,
  retryAfterSeconds: null, hint: null, ...over,
});
const loading = (): RestaurantDto => ({
  ...ready([]), status: 'loading', total: 0, fetchedAt: null, localTime: null, retryAfterSeconds: 3,
  hint: 'Die Liste wird bei OpenStreetMap geladen – beim ersten Mal kann das eine Minute dauern.',
});

const mounted: { app: App; host: HTMLElement }[] = [];
const LIST = [
  item({ id: 'node/1', name: 'O Sapo Gordo', distanceM: 72 }),
  item({ id: 'node/2', name: 'Pizza al Forno', cuisines: ['italian', 'pizza'], cuisineLabel: 'italienisch, Pizza', distanceM: 300, openNow: false, mapUrl: 'https://www.openstreetmap.org/node/2' }),
  item({ id: 'node/3', name: 'Churrasqueira Rio', cuisines: ['portuguese'], cuisineLabel: 'portugiesisch', distanceM: 1240, openNow: null, openingHours: null }),
];

async function flush() {
  for (let i = 0; i < 4; i++) {
    await Promise.resolve();
    await nextTick();
  }
}
async function mount(props: Record<string, unknown> = { lat: 37.1187, lon: -8.5186 }) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(RestaurantList, props) });
  app.mount(host);
  mounted.push({ app, host });
  await flush();
  return host;
}
const text = (host: HTMLElement) => (host.textContent ?? '').replace(/\u00a0/g, ' ');
const click = async (el: Element) => { el.dispatchEvent(new Event('click', { bubbles: true })); await flush(); };

afterEach(() => {
  mounted.forEach((m) => m.app.unmount());
  mounted.length = 0;
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('RestaurantList (#24)', () => {
  it('zeigt beim ersten Mal den Ladehinweis, fragt erneut und dann die sortierte Liste mit Herkunft', async () => {
    vi.useFakeTimers();
    const spy = vi.spyOn(api, 'findRestaurants')
      .mockResolvedValueOnce(loading())
      .mockResolvedValue(ready(LIST));
    const host = await mount();

    expect(text(host)).toContain('Liste wird bei OpenStreetMap geladen');
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0][0]).toBe('/api/v1/restaurants?lat=37.1187&lon=-8.5186&radius=1000');

    await vi.advanceTimersByTimeAsync(3_000);
    expect(spy).toHaveBeenCalledTimes(2);
    const shown = text(host);
    expect(shown).toContain('O Sapo Gordo');
    expect(shown).toContain('70 m');
    expect(shown).toContain('1,2 km');
    expect(shown).toContain('Restaurant · portugiesisch, Meeresfrüchte');
    expect(shown).toContain('Jetzt geöffnet');
    expect(shown).toContain('Jetzt geschlossen');
    expect(shown).toContain('Keine Öffnungszeiten erfasst');
    expect(shown).toContain('Rua do Porto 12');
    expect(shown).toContain('© OpenStreetMap-Mitwirkende');
    expect(shown).toContain('ODbL');
    expect(shown).toContain('Stand 27.11. 12:30 Uhr');
    expect(host.querySelector('a[href="https://www.openstreetmap.org/node/2"]')).not.toBeNull();
    // Küchen aus der Liste stehen im Filter zur Auswahl
    const cuisine = host.querySelector('select[aria-label="Küche"]') as HTMLSelectElement;
    expect([...cuisine.options].map((o) => o.textContent)).toEqual(['Alle', 'italienisch', 'Meeresfrüchte', 'Pizza', 'portugiesisch']);
  });

  it('nennt einen alten Stand mit Hinweis, wenn der Dienst nicht antwortet', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready(LIST, {
      stale: true, refreshing: false, hint: 'Letzter Stand vom 27.11., 12:30 Uhr – OpenStreetMap antwortet gerade nicht.',
    }));
    const host = await mount();
    expect(text(host)).toContain('Letzter Stand vom 27.11., 12:30 Uhr');
    expect(text(host)).toContain('Pizza al Forno');
    expect(host.querySelector('[role="status"]')?.textContent).toContain('antwortet gerade nicht');
  });

  it('zeigt bei Ausfall ohne Stand nur den Hinweis und lädt auf Wunsch erneut', async () => {
    const spy = vi.spyOn(api, 'findRestaurants')
      .mockRejectedValueOnce({ detail: 'OpenStreetMap antwortet gerade nicht. Alles andere in der Reise funktioniert weiter.' })
      .mockResolvedValue(ready(LIST));
    const host = await mount();
    expect(text(host)).toContain('Alles andere in der Reise funktioniert weiter');
    expect(host.querySelector('ul')).toBeNull();

    const retry = [...host.querySelectorAll('button')].find((b) => b.textContent?.includes('Erneut versuchen')) as HTMLButtonElement;
    await click(retry);
    expect(spy).toHaveBeenCalledTimes(2);
    expect(text(host)).toContain('O Sapo Gordo');
    expect(text(host)).not.toContain('Erneut versuchen');
  });

  it('schickt Umkreis und Offen-Filter mit und erklärt einen leeren Treffer', async () => {
    const spy = vi.spyOn(api, 'findRestaurants')
      .mockResolvedValueOnce(ready(LIST))
      .mockResolvedValue(ready([]));
    const host = await mount();

    const radius = host.querySelector('select[aria-label="Umkreis"]') as HTMLSelectElement;
    radius.value = '2000';
    radius.dispatchEvent(new Event('change', { bubbles: true }));
    await flush();
    expect(spy.mock.calls[1][0]).toContain('radius=2000');

    const open = [...host.querySelectorAll('button')].find((b) => b.textContent?.includes('Nur jetzt geöffnete')) as HTMLButtonElement;
    expect(open.getAttribute('aria-pressed')).toBe('false');
    await click(open);
    expect(open.getAttribute('aria-pressed')).toBe('true');
    expect(spy.mock.calls[2][0]).toContain('open=true');
    expect(text(host)).toContain('Nichts Passendes in diesem Umkreis');
  });
});
