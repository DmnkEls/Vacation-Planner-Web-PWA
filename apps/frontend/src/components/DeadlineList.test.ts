// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import DeadlineList, { type DeadlineRow } from './DeadlineList.vue';
import { api, type DeadlineDto } from '../api/client';
import { payWithUndo } from '../lib/payments';
import { resetUndoDelete, undoPendingDelete, undoToast } from '../lib/undoDelete';

vi.mock('../lib/payments', () => ({ payWithUndo: vi.fn(async () => true) }));

const d = (over: Partial<DeadlineDto>): DeadlineDto => ({
  tripId: 't1', kind: 'BUDGET_PAYMENT', referenceId: 'z1', title: 'Hotel', dueOn: '2027-01-12', amountInTripCurrency: 300,
  status: 'OPEN', doneOn: null, doneBySource: false, ...over,
});
const row = (over: Partial<DeadlineDto>, rest: Partial<DeadlineRow> = {}): DeadlineRow => ({ deadline: d(over), currency: 'EUR', editable: true, ...rest });
const flight = (n: number): Partial<DeadlineDto> => ({
  kind: 'ROUTE_BOARDING', referenceId: `r${n}`, title: `Flug ${n}`, dueOn: `2027-03-${String(n).padStart(2, '0')}`, amountInTripCurrency: null,
});

const mounted: { app: App; host: HTMLElement }[] = [];
async function mount(rows: DeadlineRow[]) {
  const host = document.createElement('div');
  document.body.append(host);
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ['costs', 'accommodation', 'routes'].map((x) => ({ path: `/trips/:id/${x}`, name: `trip-${x}`, component: { render: () => null } })),
  });
  await router.push('/trips/t1/costs');
  const changed = vi.fn();
  const app = createApp({ render: () => h(DeadlineList, { rows, today: '2027-01-10', onChanged: changed }) });
  app.use(createPinia()).use(router).mount(host);
  mounted.push({ app, host });
  await nextTick();
  return { host, changed };
}
const settle = () => new Promise((r) => setTimeout(r, 0));
// geschützte Leerzeichen und die Leerzeichen aus dem Aufbau der Zeile beim Vergleichen wie eines behandeln
const text = (el: Element) => (el.textContent ?? '').replace(/\s+/g, ' ').trim();
const lines = (host: HTMLElement) => [...host.querySelectorAll('li')].map(text);
const buttons = (host: HTMLElement) => [...host.querySelectorAll('button')].map(text);
const click = async (host: HTMLElement, name: string | RegExp) => {
  const hit = [...host.querySelectorAll('button')].find((b) => (typeof name === 'string' ? text(b) === name : name.test(text(b))));
  if (!hit) throw new Error(`Knopf fehlt: ${name}, vorhanden: ${buttons(host).join(' | ')}`);
  hit.click();
  await settle();
};

afterEach(() => {
  mounted.splice(0).forEach((m) => { m.app.unmount(); m.host.remove(); });
  vi.restoreAllMocks();
  vi.mocked(payWithUndo).mockReset().mockResolvedValue(true);
  resetUndoDelete();
});

describe('Fristenliste', () => {
  it('zeigt links den Tag, daneben Titel und Betrag, darunter Reise und Abstand', async () => {
    const { host } = await mount([row({ dueOn: '2027-01-30' }, { tripTitle: 'Portugal 2027' }), row({ ...flight(5) }, { tripTitle: 'Portugal 2027' })]);
    expect(lines(host)[0]).toMatch(/^30 Jan\S* Hotel 300,00 € Portugal 2027, in 20 Tagen ?Bezahlt: Hotel, 300,00 €$/);
    expect(lines(host)[1]).toMatch(/^5 M\S+ Flug 5 Portugal 2027$/);
  });

  it('nennt gleiche Tage nur einmal sichtbar, für Vorleseprogramme aber in jeder Zeile', async () => {
    const { host } = await mount([row(flight(5)), row({ ...flight(5), referenceId: 'r5b', title: 'Flug 5b' })]);
    const dates = [...host.querySelectorAll('a > span:first-child')];
    expect(dates.map((x) => x.querySelector('.sr-only') !== null)).toEqual([false, true]);
    expect(text(dates[1])).toMatch(/^5\. M/);
  });

  it('färbt nur überfällige Zahlungen und nennt den Betrag einer Stornofrist nicht als Zahlung', async () => {
    const { host } = await mount([
      row({ dueOn: '2027-01-06', status: 'MISSED', title: 'Mietwagen' }),
      row({ kind: 'ACCOMMODATION_CANCELLATION', referenceId: 'a1', title: 'Casa da Praia', amountInTripCurrency: 700 }),
    ]);
    expect([...host.querySelectorAll('li')].map((x) => x.classList.contains('bg-danger/10'))).toEqual([true, false]);
    expect(lines(host)[0]).toContain('Vor 4 Tagen fällig');
    expect(lines(host)[1]).not.toContain('700');
  });

  it('trägt „Bezahlt“ bei den Kosten ein und lädt neu, wenn die Zahlung schon weg ist', async () => {
    const { host, changed } = await mount([row({})]);
    await click(host, /^Bezahlt/);
    expect(payWithUndo).toHaveBeenCalledWith('t1', 'z1', '');
    expect(changed).not.toHaveBeenCalled(); // payWithUndo meldet sich über deleteEpoch
    vi.mocked(payWithUndo).mockResolvedValue(false);
    await click(host, /^Bezahlt/);
    expect(changed).toHaveBeenCalledTimes(1);
  });

  it('zeigt den Grund, wenn „Bezahlt“ scheitert', async () => {
    vi.mocked(payWithUndo).mockRejectedValue(new Error('Keine Verbindung'));
    const { host } = await mount([row({})]);
    await click(host, /^Bezahlt/);
    expect(text(host)).toContain('Keine Verbindung');
    expect(host.querySelector('button')!.disabled).toBe(false);
  });

  it('erledigt Stornofristen mit „Rückgängig“; Flüge und Check-ins haben keinen Knopf', async () => {
    const spy = vi.spyOn(api, 'setDeadlineDone').mockResolvedValue({} as never);
    const { host } = await mount([
      row({ kind: 'ACCOMMODATION_CANCELLATION', referenceId: 'a1', title: 'Casa da Praia' }),
      row({ kind: 'ACCOMMODATION_CHECKIN', referenceId: 'a1', title: 'Casa da Praia', dueOn: '2027-02-01' }), row(flight(5)),
    ]);
    expect(buttons(host)).toEqual(['Erledigt: Casa da Praia']);
    await click(host, /^Erledigt/);
    expect(spy).toHaveBeenLastCalledWith('t1', 'ACCOMMODATION_CANCELLATION', 'a1', true);
    expect(undoToast.value?.label).toBe('Stornofrist Casa da Praia erledigt');
    undoPendingDelete();
    await settle();
    expect(spy).toHaveBeenLastCalledWith('t1', 'ACCOMMODATION_CANCELLATION', 'a1', false);
  });

  it('öffnet Abgehaktes wieder; Bezahltes ändert man bei den Kosten', async () => {
    const spy = vi.spyOn(api, 'setDeadlineDone').mockResolvedValue({} as never);
    const { host, changed } = await mount([
      row({ status: 'DONE', doneOn: '2027-01-04', doneBySource: true }),
      row({ referenceId: 'z2', title: 'Fähre', status: 'DONE', doneOn: '2027-01-04' }),
    ]);
    expect(lines(host)[0]).toMatch(/Bezahlt am 4\. Jan/);
    expect(buttons(host)).toEqual(['Wieder öffnen: Fähre, 300,00 €']);
    await click(host, /^Wieder öffnen/);
    expect(spy).toHaveBeenCalledWith('t1', 'BUDGET_PAYMENT', 'z2', false);
    expect(changed).toHaveBeenCalledTimes(1);
  });

  it('hat ohne Schreibrecht und bei Stornofristen über alle Reisen nur die Zeile, die zur Quelle führt', async () => {
    const { host } = await mount([
      row({}, { editable: false }),
      row({ kind: 'ACCOMMODATION_CANCELLATION', referenceId: 'a1' }, { tripTitle: 'Norwegen' }), row(flight(5), { editable: false }),
    ]);
    expect(buttons(host)).toEqual([]);
    expect([...host.querySelectorAll('a')].map((a) => a.getAttribute('href')))
      .toEqual(['/trips/t1/costs?ansicht=geplant', '/trips/t1/accommodation', '/trips/t1/routes']);
  });

  it('kürzt lange Listen und führt danach zur ersten neuen Zeile', async () => {
    const { host } = await mount(Array.from({ length: 14 }, (_, i) => row(flight(i + 1))));
    const start = lines(host).length;
    expect([8, 10]).toContain(start); // Handy, Computer
    await click(host, `${14 - start} weitere anzeigen`);
    await nextTick();
    expect(lines(host)).toHaveLength(14);
    expect(text(document.activeElement!)).toContain(`Flug ${start + 1}`);
    const short = await mount(Array.from({ length: start + 1 }, (_, i) => row(flight(i + 1))));
    expect(lines(short.host)).toHaveLength(start + 1); // ein Knopf statt einer einzigen Zeile spart nichts
  });
});
