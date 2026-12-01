// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, ref, type App } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import DeadlineList from './DeadlineList.vue';
import { api, type DeadlineDto } from '../api/client';
import { formatDate } from '../lib/format';

const d = (over: Partial<DeadlineDto>): DeadlineDto => ({
  tripId: 't1', kind: 'BUDGET_PAYMENT', referenceId: 'z1', title: 'Hotel', dueOn: '2027-01-12', amountInTripCurrency: 300,
  status: 'OPEN', doneOn: null, doneBySource: false, ...over,
});

const mounted: { app: App; host: HTMLElement }[] = [];

async function mount(deadlines: DeadlineDto[], props: Record<string, unknown> = {}) {
  const host = document.createElement('div');
  document.body.append(host);
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/trips/:id/costs', name: 'trip-costs', component: { render: () => null } },
      { path: '/trips/:id/accommodation', name: 'trip-accommodation', component: { render: () => null } },
      { path: '/trips/:id/routes', name: 'trip-routes', component: { render: () => null } },
    ],
  });
  await router.push('/trips/t1/costs');
  const changed = vi.fn();
  const app = createApp({ render: () => h(DeadlineList, { deadlines, today: '2027-01-10', editable: true, onChanged: changed, ...props }) });
  app.use(router);
  app.mount(host);
  mounted.push({ app, host });
  await nextTick();
  return { host, router, changed };
}

// Klick absetzen und Rendern sowie die asynchrone Navigation des Routers abwarten
const click = async (el: Element) => { el.dispatchEvent(new Event('click', { bubbles: true })); await nextTick(); await new Promise((r) => setTimeout(r, 0)); };
// geschützte Leerzeichen (Datum bleibt in einem Stück) beim Vergleichen wie normale behandeln
const text = (host: HTMLElement) => (host.textContent ?? '').replace(/\u00a0/g, ' ');

afterEach(() => {
  mounted.forEach((m) => m.app.unmount());
  mounted.length = 0;
  vi.restoreAllMocks();
});

describe('Fristenliste', () => {
  it('zeigt Verpasstes, Anstehendes und Erledigtes in dieser Reihenfolge mit Art, Datum und Betrag', async () => {
    const { host } = await mount([
      d({ dueOn: '2027-01-15', title: 'Flüge Porto', amountInTripCurrency: 476 }),
      d({ referenceId: 'z0', dueOn: '2027-01-05', status: 'MISSED', title: 'Mietwagen' }),
      d({ referenceId: 'a1', kind: 'ACCOMMODATION_CHECKIN', title: 'Casa da Praia', dueOn: '2027-03-01', status: 'DONE', doneOn: '2027-02-20', amountInTripCurrency: null }),
    ]);
    const labels = [...host.querySelectorAll('.section-label')].map((e) => e.firstChild?.textContent?.trim()); // Text ohne den Info-Kreis
    expect(labels).toEqual(['Verpasst', 'Anstehend', 'Erledigt']);
    expect(host.querySelectorAll('li')).toHaveLength(3);
    expect([...host.querySelectorAll('.chip')].map((e) => e.textContent)).toEqual(['verpasst', 'offen', 'erledigt']);
    expect(text(host)).toContain('Zahlung · 15. Jan. (in 5 Tagen) · 476,00');
    expect(text(host)).toContain('Zahlung · 5. Jan. (vor 5 Tagen)'); // verpasst: Tag ohne Jahr im selben Jahr
    expect(host.textContent).toContain('5.\u00a0Jan.'); // Datum bricht am Telefon nicht auseinander
    // Format wie format.ts es ausgibt (Monatsnamen unterscheiden sich je Laufzeitumgebung)
    // erledigt: kein Countdown mehr, dafür das Erledigt-Datum
    expect(text(host)).toContain(`Check-in · ${formatDate('2027-03-01', true)} · erledigt am ${formatDate('2027-02-20', true)}`);
    expect(text(host)).not.toContain('in 50 Tagen');
    expect(host.querySelector('.chip-danger')).not.toBeNull();
  });

  it('setzt das Häkchen über die API und meldet die Änderung; vom Fachmodul Erledigte bleiben gesperrt', async () => {
    const spy = vi.spyOn(api, 'setDeadlineDone').mockResolvedValue({} as never);
    const { host, changed } = await mount([
      d({ referenceId: 'z9', dueOn: '2027-01-05', status: 'DONE', doneOn: '2027-01-04', doneBySource: true }),
      d({ referenceId: 'z1' }),
    ]);
    const checks = [...host.querySelectorAll('li button:first-child')] as HTMLButtonElement[];
    expect(checks.map((b) => b.getAttribute('aria-label'))).toEqual(['Hotel erledigen', 'Hotel wieder öffnen']);
    expect(checks[1].disabled).toBe(true); // Bezahltag führt das Budget
    await click(checks[0]);
    expect(spy).toHaveBeenCalledWith('t1', 'BUDGET_PAYMENT', 'z1', true);
    expect(changed).toHaveBeenCalledTimes(1);
  });

  it('führt die Zeile in den Bereich der Quelle; ohne Editierrecht gibt es kein Häkchen', async () => {
    const { host, router } = await mount(
      [d({ referenceId: 'a1', kind: 'ACCOMMODATION_CANCELLATION' }), d({ referenceId: 'r1', kind: 'ROUTE_BOARDING', amountInTripCurrency: null })],
      { editable: false },
    );
    expect(host.querySelectorAll('li button')).toHaveLength(2); // nur die Zeilen selbst
    await click(host.querySelector('li:last-child button') as Element);
    expect(router.currentRoute.value.name).toBe('trip-routes');
    await click(host.querySelector('li:first-child button') as Element);
    expect(router.currentRoute.value.name).toBe('trip-accommodation');
  });

  it('zeigt den Leertext, wenn nichts ansteht', async () => {
    const { host } = await mount([], { emptyText: 'Noch nichts' });
    expect(text(host)).toBe('Noch nichts');
  });
});

// Reaktivität: eine Änderung der Liste erscheint ohne Neu-Mounten
describe('Fristenliste (reaktiv)', () => {
  it('aktualisiert die Abschnitte, wenn die Liste neu geladen wird', async () => {
    const list = ref<DeadlineDto[]>([d({})]);
    const host = document.createElement('div');
    document.body.append(host);
    const router = createRouter({ history: createMemoryHistory(), routes: [] });
    const app = createApp({ render: () => h(DeadlineList, { deadlines: list.value, today: '2027-01-10' }) });
    app.use(router);
    app.mount(host);
    mounted.push({ app, host });
    await nextTick();
    expect(text(host)).toContain('Anstehend');
    list.value = [d({ status: 'MISSED', dueOn: '2027-01-01' })];
    await nextTick();
    expect(text(host)).toContain('Verpasst');
    expect(text(host)).not.toContain('Anstehend');
  });
});
