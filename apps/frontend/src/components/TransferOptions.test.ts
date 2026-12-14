// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick } from 'vue';
import { api } from '../api/client';
import TransferOptions from './TransferOptions.vue';

describe('TransferOptions', () => {
  afterEach(() => { vi.restoreAllMocks(); document.body.innerHTML = ''; });

  it('zeigt die Optionen mit Dauer und ohne Preisangabe', async () => {
    vi.spyOn(api, 'transferOptions').mockResolvedValue([
      { mode: 'WALK', minutes: 17, meters: 1000, note: 'Zu Fuß, Gepäck nicht berücksichtigt.', mapsUrl: 'https://www.google.com/maps/dir/' },
      { mode: 'TAXI', minutes: 9, meters: 4000, note: 'Der Preis ist nicht hinterlegt.', mapsUrl: 'https://www.google.com/maps/dir/' },
    ]);
    const host = document.createElement('div');
    document.body.appendChild(host);
    const app = createApp({ render: () => h(TransferOptions, { fromLat: 38.7, fromLon: -9.1, toLat: 38.71, toLon: -9.13, toName: 'Casa Azul' }) });
    app.mount(host);
    await new Promise((r) => setTimeout(r, 0));
    await nextTick();

    expect(host.textContent).toContain('Zu Fuß · ca. 17 Min. nach Casa Azul');
    expect(host.textContent).toContain('Taxi · ca. 9 Min.');
    expect(host.textContent).not.toContain('€');
    app.unmount();
  });
});
