// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import RestaurantList from './RestaurantList.vue';
import { api, type ActivityInput, type RestaurantDto, type RestaurantItemDto } from '../api/client';
import { useMeStore } from '../stores/me';
import { useTripDetailStore } from '../stores/tripDetail';

// Der Link „im Tagesplan ansehen“ braucht einen Router; Pinia liefert die Berechtigung (canEdit) der Reise.
const router = createRouter({
  history: createMemoryHistory(),
  routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null } }],
});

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
async function mount(props: Record<string, unknown> = { lat: 37.1187, lon: -8.5186 }, edit: { userId: string } | null = null) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(RestaurantList, props) });
  const pinia = createPinia();
  setActivePinia(pinia);
  app.use(pinia);
  await router.push('/');
  app.use(router);
  if (edit) {
    // wer die Reise ändern darf, sieht „Für einen Tag übernehmen“
    useMeStore().me = { userId: edit.userId, displayName: 'Ann' };
    useTripDetailStore().participants = [{ tripId: 't1', userId: edit.userId, role: 'EDITOR', displayName: 'Ann' }];
  }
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
    expect(host.querySelector('a[href^="https://www.google.com/maps/search/"]')).not.toBeNull();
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

describe('RestaurantList: Für einen Tag übernehmen (#24 → #23)', () => {
  const PROPS = {
    tripId: 't1', lat: 37.1187, lon: -8.5186, start: '2027-05-01', end: '2027-05-03', currency: 'EUR',
  };
  const EDITOR = { userId: 'u1' };
  const button = (host: HTMLElement, part: string) =>
    [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(part)
      || b.getAttribute('aria-label')?.includes(part)) as HTMLButtonElement;

  it('zeigt Gerichte mit Übersetzung und ohne sichere Übersetzung nur den Namen der Karte', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready([item({ website: 'https://lokal.example' })]));
    vi.spyOn(api, 'menusNearest').mockResolvedValue(undefined);
    vi.spyOn(api, 'menus').mockResolvedValue([{
      id: 'node/1', status: 'OK', menuUrl: 'https://lokal.example/carta', currency: 'EUR', priceTypical: 14, priceLevel: 2, priceCount: 3, checkedAt: null,
      items: [
        { original: 'Pulpo a la plancha', german: 'Gegrillter Oktopus', section: 'Hauptgericht', price: 14, currency: 'EUR' },
        { original: 'La Llorona', german: '', section: 'Hauptgericht', price: 9, currency: 'EUR' },
        { original: 'Pizza', german: 'Pizza', section: 'Hauptgericht', price: 11, currency: 'EUR' },
      ],
    }]);
    const host = await mount();
    const dishes = [...host.querySelectorAll('details li')].map((li) => [...li.querySelectorAll('span.block')].map((e) => e.textContent));
    expect(dishes).toEqual([['Gegrillter Oktopus', 'Pulpo a la plancha'], ['La Llorona'], ['Pizza']]);
    expect(text(host)).toContain('was unsicher war, steht im Original');
  });

  it('zeigt die Auswahl nur, wer die Reise ändern darf', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready(LIST));
    const viewer = await mount(PROPS);
    expect(button(viewer, 'übernehmen')).toBeUndefined();
  });

  it('legt das Lokal mit gewähltem Tag und Uhrzeit als Essen-Aktivität an und bestätigt mit Link in den Tagesplan', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready(LIST));
    const add = vi.spyOn(api, 'addActivity').mockResolvedValue({} as Awaited<ReturnType<typeof api.addActivity>>);
    const host = await mount(PROPS, EDITOR);

    await click(button(host, 'für einen Tag übernehmen'));
    expect(text(host)).toContain('Ohne Uhrzeit wird das Lokal eine Idee für den Tag');
    const day = host.querySelector('select[aria-label="Reisetag für das Lokal"]') as HTMLSelectElement;
    expect([...day.options].map((o) => o.value)).toEqual(['2027-05-01', '2027-05-02', '2027-05-03']);
    expect(day.value).toBe('2027-05-01'); // der erste Reisetag, wenn heute keiner davon ist
    day.value = '2027-05-02';
    day.dispatchEvent(new Event('change', { bubbles: true }));
    const time = host.querySelector('input[type="time"]') as HTMLInputElement;
    time.value = '19:30';
    time.dispatchEvent(new Event('input', { bubbles: true }));
    await flush();

    await click(button(host, 'In den Tagesplan übernehmen'));
    expect(add).toHaveBeenCalledTimes(1);
    const [tripId, input] = add.mock.calls[0];
    expect(tripId).toBe('t1');
    expect(input).toMatchObject({
      date: '2027-05-02', startTime: '19:30', title: 'O Sapo Gordo', category: 'FOOD', placeName: 'O Sapo Gordo',
      latitude: 37.1187, longitude: -8.5186, link: 'https://www.openstreetmap.org/node/1', bookingStatus: 'OPEN',
    });
    expect(input.amount).toBeNull();
    expect(text(host)).toContain('für 2. Mai 2027, 19:30 Uhr übernommen');
    const link = host.querySelector('a[href="/trips/t1/activities?date=2027-05-02"]') as HTMLAnchorElement;
    expect(link.textContent).toContain('im Tagesplan ansehen');
    // das übernommene Lokal bietet kein zweites Anlegen an, die anderen weiter
    const entry = [...host.querySelectorAll('li')].find((li) => li.textContent?.includes('O Sapo Gordo')) as HTMLElement;
    expect([...entry.querySelectorAll('button')].some((b) => (b.textContent ?? '').includes('übernehmen'))).toBe(false);
    expect(button(host, 'für einen Tag übernehmen')).toBeTruthy();
  });

  it('macht ohne Uhrzeit eine Idee für den Tag und zeigt einen Fehler des Backends, ohne die Liste zu verlieren', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready(LIST));
    const add = vi.spyOn(api, 'addActivity')
      .mockRejectedValueOnce(new Error('Netzwerk'))
      .mockResolvedValue({} as Awaited<ReturnType<typeof api.addActivity>>);
    const host = await mount(PROPS, EDITOR);

    await click(button(host, 'für einen Tag übernehmen'));
    await click(button(host, 'Als Idee übernehmen'));
    expect(host.querySelector('[role="alert"]')?.textContent).toContain('Netzwerk');
    expect(text(host)).toContain('Pizza al Forno');

    await click(button(host, 'Als Idee übernehmen'));
    expect(add.mock.calls[1][1]).toMatchObject({ date: '2027-05-01', startTime: null, title: 'O Sapo Gordo' });
    expect(text(host)).toContain('als Idee für 1. Mai 2027 übernommen');
  });

  it('erklärt, dass es ohne Reisezeitraum keinen Tag für das Lokal gibt', async () => {
    vi.spyOn(api, 'findRestaurants').mockResolvedValue(ready(LIST));
    const add = vi.spyOn(api, 'addActivity');
    const host = await mount({ ...PROPS, start: null, end: null }, EDITOR);

    await click(button(host, 'für einen Tag übernehmen'));
    expect(text(host)).toContain('Die Reise hat noch keinen Zeitraum');
    expect(button(host, 'Als Idee übernehmen').disabled).toBe(true);
    expect(add).not.toHaveBeenCalled();
  });
});
