// @vitest-environment happy-dom
// Heute-Modus mitten in der Reise: Die Uhr steht auf dem zweiten Reisetag von „Portugal 2027“ (Mock: +65 Tage),
// an dem drei Aktivitäten geplant sind.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openApp, settle, type OpenApp } from '../test/app';
import { created } from '../test/maplibreStub';

vi.mock('../config', () => import('../test/mockConfig'));
vi.mock('maplibre-gl', () => import('../test/maplibreStub'));

let ui: OpenApp;
const realNow = Date.now();
const original = Object.getOwnPropertyDescriptor(navigator, 'geolocation');
function setGeolocation(desc: PropertyDescriptor | undefined | null) {
  if (desc) Object.defineProperty(navigator, 'geolocation', { ...desc, configurable: true });
  else delete (navigator as unknown as Record<string, unknown>).geolocation;
}

beforeEach(() => {
  const day = new Date(realNow);
  day.setDate(day.getDate() + 65);
  day.setHours(7, 30, 0, 0);
  vi.useFakeTimers({ toFake: ['Date'], now: day, shouldAdvanceTime: true });
});
afterEach(() => {
  ui?.close();
  vi.useRealTimers();
  setGeolocation(original);
});

describe('Heute', () => {
  it('zeigt nur den Heute-Modus, nicht die Kacheln der Reise darüber', async () => {
    ui = await openApp('/trips/t1/heute');
    await ui.see('Erledigt', 3000);
    expect(document.querySelector('nav[aria-label="Bereiche"]')).toBeNull();
  });

  it('hakt den nächsten Stopp ab, auch wenn man vor dem Laden der Liste tippt', async () => {
    ui = await openApp('/trips/t1/heute');
    await ui.see('Erledigt', 3000);
    const next = document.querySelector('[aria-label="Nächster Stopp"]')!.textContent;
    await ui.click('Erledigt');
    await settle(300);
    expect(document.querySelector('[aria-label="Nächster Stopp"]')?.textContent).not.toBe(next);
  });

  it('zeichnet die Stopps auf der Karte und zeigt den Standort erst auf Wunsch', async () => {
    let report: ((p: { coords: { latitude: number; longitude: number } }) => void) | undefined;
    const geo = {
      watchPosition: vi.fn((ok: typeof report) => { report = ok; return 7; }),
      clearWatch: vi.fn(),
    };
    setGeolocation({ value: geo, configurable: true });

    ui = await openApp('/trips/t1/heute');
    await ui.see('Standort zeigen', 3000);
    await settle(100);
    expect(created.length).toBeGreaterThan(0);
    expect(geo.watchPosition).not.toHaveBeenCalled();

    await ui.click('Standort zeigen');
    expect(geo.watchPosition).toHaveBeenCalledOnce();
    report?.({ coords: { latitude: 37.1, longitude: -8.4 } });
    await settle(100);

    ui.close();
    expect(geo.clearWatch).toHaveBeenCalledWith(7);
  });

  it('ohne Standortdienst bleibt die Karte ohne Position', async () => {
    setGeolocation(null);
    const proto = Object.getPrototypeOf(navigator);
    const protoDesc = Object.getOwnPropertyDescriptor(proto, 'geolocation');
    if (protoDesc) Object.defineProperty(proto, 'geolocation', { ...protoDesc, configurable: true }), delete proto.geolocation;
    try {
    ui = await openApp('/trips/t1/heute');
    await ui.see('Standort zeigen', 3000);
    await ui.click('Standort zeigen');
    expect(ui.text()).toMatch(/nicht verfügbar/);
    } finally {
      if (protoDesc) Object.defineProperty(proto, 'geolocation', protoDesc);
    }
  });
});
