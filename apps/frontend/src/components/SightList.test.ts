// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import SightList from './SightList.vue';
import { api } from '../api/client';
import { mockSights } from '../mock/mockApi';

const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:p(.*)*', component: { render: () => null } }] });
const mounted: App[] = [];

async function flush() {
  for (let i = 0; i < 5; i++) {
    await Promise.resolve();
    await nextTick();
  }
}

async function mount() {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(SightList, { tripId: 't1', lat: 38.72, lon: -9.13, currency: 'EUR' }) });
  const pinia = createPinia();
  setActivePinia(pinia);
  app.use(pinia).use(router);
  await router.push('/');
  app.mount(host);
  mounted.push(app);
  await flush();
  return host;
}

const buttons = (host: HTMLElement, text: string) =>
  [...host.querySelectorAll('button')].filter((b) => b.textContent?.trim() === text);

afterEach(() => {
  mounted.splice(0).forEach((a) => a.unmount());
  document.body.innerHTML = '';
  vi.restoreAllMocks();
});

describe('SightList', () => {
  it('zeigt Orte, Arten zur Auswahl und fragt Filter beim Backend an', async () => {
    const find = vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    const host = await mount();
    expect(host.textContent).toContain('Museu do Azulejo');
    expect([...host.querySelectorAll('select[aria-label="Art des Orts"] option')].map((o) => o.textContent))
      .toContain('Museum (1)');

    buttons(host, 'Kostenlos')[0].click();
    await flush();
    expect(find).toHaveBeenLastCalledWith(expect.stringContaining('free=true'));
    expect(buttons(host, 'Kostenlos')[0].getAttribute('aria-pressed')).toBe('true');
    expect(host.textContent).not.toContain('Museu do Azulejo');
  });

  it('lädt die Kurzinfo erst auf Tipp und nur einmal', async () => {
    vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    const wiki = vi.spyOn(api, 'wikiSummary').mockResolvedValue({
      wikidata: 'Q1471529', title: 'Museu Nacional do Azulejo', language: 'de', languages: 24, license: 'CC BY-SA 4.0',
      extract: 'Das Museum zeigt portugiesische Fliesenkunst.', url: 'https://de.wikipedia.org/wiki/Museu_Nacional_do_Azulejo',
    });
    const host = await mount();
    expect(wiki).not.toHaveBeenCalled();
    expect(buttons(host, 'Kurzinfo')).toHaveLength(5); // alle Orte; ohne Wikidata kommt der Text aus Wikivoyage oder den Tags

    const first = buttons(host, 'Kurzinfo')[0];
    first.click();
    await flush();
    expect(wiki).toHaveBeenCalledWith('Q1471529');
    expect(first.getAttribute('aria-expanded')).toBe('true');
    expect(host.textContent).toContain('Das Museum zeigt portugiesische Fliesenkunst.');
    expect(host.textContent).toContain('Artikel in 24 Sprachen');

    first.click();
    await flush();
    first.click();
    await flush();
    expect(wiki).toHaveBeenCalledTimes(1);
  });

  it('zeigt bei Orten ohne Wikidata eine Beschreibung aus Wikivoyage mit Quelle', async () => {
    vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    const wiki = vi.spyOn(api, 'wikiSummary').mockResolvedValue(undefined);
    const describe = vi.spyOn(api, 'placeDescription').mockResolvedValue({
      text: 'Ein Hügel mit Blick über die Stadt.', source: 'wikivoyage', language: 'de',
      url: 'https://de.wikivoyage.org/wiki/Aussichtspunkt', license: 'CC BY-SA 4.0',
    });
    const host = await mount();
    const card = [...host.querySelectorAll('li')].find((li) => li.textContent?.includes('Miradouro da Graça'))!;
    const withoutWikidata = [...card.querySelectorAll('button')].find((b) => b.textContent?.includes('Kurzinfo'))!;
    withoutWikidata.click();
    await flush();
    expect(wiki).not.toHaveBeenCalled();
    expect(describe).toHaveBeenCalledTimes(1);
    expect(host.textContent).toContain('Ein Hügel mit Blick über die Stadt.');
    expect(host.textContent).toContain('Wikivoyage');
  });

  it('zeigt den Text des Steckbriefs nicht doppelt, sobald die Kurzinfo offen ist', async () => {
    vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    vi.spyOn(api, 'sightProfiles').mockImplementation(async (ids) => ids.map((id) => ({
      id, status: 'OK', description: 'Steckbrief: Fliesen aus fünf Jahrhunderten.', traits: [], duration: null, sourceUrl: null,
    })));
    vi.spyOn(api, 'wikiSummary').mockResolvedValue({
      wikidata: 'Q1471529', title: 'Museu Nacional do Azulejo', language: 'de', languages: 1, license: 'CC BY-SA 4.0',
      extract: 'Kurzinfo: Fliesen aus fünf Jahrhunderten.', url: 'https://de.wikipedia.org/wiki/Museu_Nacional_do_Azulejo',
    });
    const host = await mount();
    const card = buttons(host, 'Kurzinfo')[0].closest('li')!;
    expect(card.textContent).toContain('Steckbrief: Fliesen');
    buttons(host, 'Kurzinfo')[0].click();
    await flush();
    expect(card.textContent).toContain('Kurzinfo: Fliesen');
    expect(card.textContent).not.toContain('Steckbrief: Fliesen');
    expect(card.textContent).toMatch(/Artikel in 1 Sprache(?!n)/);
  });

  it('lässt eine deutsche Übersetzung stehen, wenn die Kurzinfo nur das englische Original hat', async () => {
    vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    vi.spyOn(api, 'sightProfiles').mockImplementation(async (ids) => ids.map((id) => ({
      id, status: 'OK', description: 'Das Museum zeigt Fliesen.', traits: [], duration: null, sourceUrl: 'https://en.wikipedia.org/wiki/Museu', translated: true,
    })));
    vi.spyOn(api, 'wikiSummary').mockResolvedValue({
      wikidata: 'Q1471529', title: 'Museu', language: 'en', languages: 2, license: 'CC BY-SA 4.0',
      extract: 'The museum shows tiles.', url: 'https://en.wikipedia.org/wiki/Museu',
    });
    const host = await mount();
    const card = buttons(host, 'Kurzinfo')[0].closest('li')!;
    buttons(host, 'Kurzinfo')[0].click();
    await flush();
    expect(card.textContent).toContain('The museum shows tiles.');
    expect(card.textContent).toContain('Das Museum zeigt Fliesen.');
    expect(card.textContent).toContain('maschinell übersetzt');
  });

  it('sagt ehrlich, wenn es keinen Artikel gibt', async () => {
    vi.spyOn(api, 'findSights').mockImplementation(async (q) => mockSights(q));
    vi.spyOn(api, 'wikiSummary').mockResolvedValue(undefined);
    const host = await mount();
    buttons(host, 'Kurzinfo')[0].click();
    await flush();
    expect(host.textContent).toContain('Kein deutscher oder englischer Wikipedia-Artikel.');
  });
});
