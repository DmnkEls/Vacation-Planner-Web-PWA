// @vitest-environment happy-dom
import { afterEach, describe, expect, it } from 'vitest';
import { createApp, h, type App } from 'vue';
import WeatherIcon from './WeatherIcon.vue';
import { describeCode, type WeatherIconKind } from '../lib/weather';

const KINDS: WeatherIconKind[] = ['sun', 'partly', 'cloud', 'fog', 'drizzle', 'rain', 'snow', 'showers', 'storm', 'variable'];
let app: App | null = null;

function mount(kind: WeatherIconKind, label = 'Regen') {
  const host = document.createElement('div');
  document.body.append(host);
  app = createApp({ render: () => h(WeatherIcon, { kind, label, size: 24 }) });
  app.mount(host);
  return host.querySelector('svg')!;
}

afterEach(() => {
  app?.unmount();
  document.body.replaceChildren();
});

describe('WeatherIcon', () => {
  it('nennt den Zustand für Screenreader und färbt ihn nicht als Text', () => {
    const svg = mount('rain');
    expect(svg.getAttribute('role')).toBe('img');
    expect(svg.getAttribute('aria-label')).toBe('Regen');
    expect(svg.getAttribute('width')).toBe('24');
    expect(svg.getAttribute('height')).toBe('24');
  });

  it('hat für jeden Wettercode ein eigenes Symbol ohne Textbausteine (kein Emoji-Ersatz)', () => {
    const shapes = new Set<string>();
    for (const kind of KINDS) {
      const svg = mount(kind, kind);
      expect(svg.textContent?.trim()).toBe('');
      shapes.add(Array.from(svg.children).map((g) => (g as Element).outerHTML).join('|'));
    }
    // Jeder Zustand hat mindestens eine Form; nur „Wechselhaft“ teilt sich bewusst das Symbol von „Heiter“.
    expect(shapes.size).toBe(KINDS.length - 1);
  });

  it('passt zu den Symbolnamen aus describeCode', () => {
    for (const code of [0, 1, 3, 45, 51, 63, 71, 81, 85, 95, 99]) {
      expect(KINDS).toContain(describeCode(code).icon);
    }
    // Nicht belegte Codes fallen auf „Wechselhaft“, nicht auf nichts.
    expect(describeCode(30).icon).toBe('variable');
  });
});
