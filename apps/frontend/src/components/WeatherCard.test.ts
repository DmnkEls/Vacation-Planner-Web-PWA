// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, type App } from 'vue';
import { createPinia } from 'pinia';
import WeatherCard from './WeatherCard.vue';
import { api, type DailyForecastDto } from '../api/client';
import { todayIso } from '../lib/format';

let app: App | null = null;
let host: HTMLElement;
const plus = (n: number) => { const d = new Date(); d.setDate(d.getDate() + n); return todayIso(d); };

async function mount(end: string, folded = false) {
  host = document.createElement('div');
  document.body.append(host);
  app = createApp({ render: () => h(WeatherCard, { tripId: `w-${end}`, lat: 51.2, lon: 6.8, start: plus(-5), end, folded }) });
  app.use(createPinia());
  app.mount(host);
  await vi.waitFor(() => expect(host.textContent).toContain(folded ? 'Heute 10°' : 'Morgens'));
}
const text = () => (host.textContent ?? '').replace(/\s+/g, ' ');

beforeEach(() => {
  vi.spyOn(api, 'listAccommodation').mockResolvedValue([]);
  vi.spyOn(api, 'dailyForecast').mockImplementation(async (_lat, _lon, from, to) => ({
    status: 'ready', stale: false, latitude: 51.2, longitude: 6.8, timezone: 'Europe/Berlin', fetchedAt: new Date().toISOString(),
    horizonEnd: plus(15), hint: null,
    days: [0, 1, 2, 3].map(plus).filter((d) => d >= from && d <= to).map((date, i) => ({
      date, code: 3, maxTempC: 10 + i, minTempC: 5, rainChance: 0, windSpeedKmh: 5,
      parts: [{ part: 'MORNING', code: 3, tempC: 20 + i, rainChance: 0 }],
    })),
  }) as unknown as DailyForecastDto);
});
afterEach(() => { app?.unmount(); host.remove(); vi.restoreAllMocks(); });

describe('Wetterkarte', () => {
  it('am letzten Reisetag steht eine Zeile da und keine Aufforderung zum Antippen', async () => {
    await mount(plus(0));
    expect(text()).toContain('Letzter Reisetag');
    expect(text()).not.toContain('Tag antippen');
    expect(host.querySelectorAll('button[aria-pressed]')).toHaveLength(0);
  });

  it('eingeklappt steht eine Zeile da, die Tage kommen erst auf Tipp', async () => {
    await mount(plus(3), true);
    expect(text()).toContain('Heute 10°, Bewölkt');
    expect(host.querySelectorAll('button[aria-pressed]')).toHaveLength(0);
    const toggle = host.querySelector<HTMLButtonElement>('[aria-controls="weather-days"]')!;
    toggle.click();
    await vi.waitFor(() => expect(host.querySelectorAll('button[aria-pressed]')).toHaveLength(4));
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
  });

  it('bei mehreren Tagen zeigt ein Tipp auf einen Tag dessen Abschnitte', async () => {
    await mount(plus(3));
    expect(text()).toContain('Tag antippen für andere Tage');
    const days = host.querySelectorAll<HTMLButtonElement>('button[aria-pressed]');
    expect(days).toHaveLength(4);
    days[3].click();
    await vi.waitFor(() => expect(days[3].getAttribute('aria-pressed')).toBe('true'));
    expect(text()).toContain('23');
  });
});
