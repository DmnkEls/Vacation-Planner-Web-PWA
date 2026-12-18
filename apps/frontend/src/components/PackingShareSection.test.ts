// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import PackingShareSection from './PackingShareSection.vue';
import { api } from '../api/client';

const mounted: { app: App; host: HTMLElement }[] = [];

async function mount() {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(PackingShareSection, { tripId: 't1' }) });
  app.mount(host);
  mounted.push({ app, host });
  await new Promise((r) => setTimeout(r, 0));
  await nextTick();
  return host;
}

const button = (host: HTMLElement, label: string) =>
  [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === label) as HTMLButtonElement;

afterEach(() => {
  mounted.forEach((m) => m.app.unmount());
  mounted.length = 0;
  vi.restoreAllMocks();
  delete (navigator as unknown as Record<string, unknown>).share;
});

describe('Packliste teilen', () => {
  it('zeigt den Link nie als Text, sondern öffnet das Teilen-Menü', async () => {
    vi.spyOn(api, 'listPackingShareLinks').mockResolvedValue([]);
    const create = vi
      .spyOn(api, 'createPackingShareLink')
      .mockResolvedValue({ id: 'l1', createdAt: '2027-01-01T10:00:00Z', token: 'geheim123' });
    const share = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });

    const host = await mount();
    button(host, 'Link erstellen').click();
    await new Promise((r) => setTimeout(r, 0));
    await nextTick();

    // Der Token wird auf dem Gerät erzeugt (43 Zeichen Base64-URL) und mit der Anlage gesendet.
    const sent = create.mock.calls[0][1];
    expect(sent).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(host.textContent).not.toContain(sent);
    expect(host.textContent).not.toContain('/packing/shared/');
    button(host, 'Teilen').click();
    await new Promise((r) => setTimeout(r, 0));
    expect(share).toHaveBeenCalledWith(expect.objectContaining({ url: expect.stringContaining(`/packing/shared/${sent}`) }));
  });
});
