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
  return document.body; // das Fenster hängt am Seitenrumpf
}

const button = (host: HTMLElement, label: string | RegExp) =>
  [...host.querySelectorAll('button')].find((b) => (typeof label === 'string' ? b.textContent?.trim() === label : label.test(b.textContent ?? ''))) as HTMLButtonElement;

afterEach(() => {
  mounted.forEach((m) => { m.app.unmount(); m.host.remove(); });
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
    expect(button(host, /^Liste teilen/).textContent).toContain('nicht geteilt');
    button(host, /^Liste teilen/).click();
    await nextTick();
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

  it('nennt in der Zeile, wie viele Links gelten, und nimmt einen zurück', async () => {
    const links = [{ id: 'l1', createdAt: '2027-01-01T10:00:00Z' }, { id: 'l2', createdAt: '2027-01-03T10:00:00Z' }];
    vi.spyOn(api, 'listPackingShareLinks').mockImplementation(async () => [...links]);
    const revoke = vi.spyOn(api, 'revokePackingShareLink').mockImplementation(async (_t, id) => { links.splice(links.findIndex((l) => l.id === id), 1); });
    const host = await mount();
    expect(button(host, /^Liste teilen/).textContent).toContain('2 Links');
    button(host, /^Liste teilen/).click();
    await nextTick();
    expect(host.textContent).toContain('Aktiver Link seit 01.01.2027');
    button(host, 'Widerrufen').click();
    await vi.waitFor(() => expect(button(host, /^Liste teilen/).textContent).toContain('1 Link'));
    expect(revoke).toHaveBeenCalledWith('t1', 'l1');
  });
});
