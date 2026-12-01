// @vitest-environment happy-dom
import { afterEach, describe, expect, it } from 'vitest';
import { createApp, h, nextTick, type App } from 'vue';
import LeaveProposalList from './LeaveProposalList.vue';
import type { LeaveProposalDto } from '../api/client';
import { formatDate } from '../lib/format';

const fd = (iso: string, withYear = false) => formatDate(iso, withYear).replace(/\u00a0/g, ' ');

const p = (over: Partial<LeaveProposalDto>): LeaveProposalDto => ({
  startDate: '2027-12-25', endDate: '2028-01-02', leaveDays: 5, freeDays: 9, freeDaysPerLeaveDay: 1.8, holidaysUsed: 0,
  holidays: [{ date: '2028-01-01', name: 'Neujahr' }], bridgeDays: [], leaveDaysByYear: { '2027': 5 }, ...over,
});

const mounted: App[] = [];
afterEach(() => {
  mounted.forEach((app) => app.unmount());
  mounted.length = 0;
});

async function mount(proposals: LeaveProposalDto[]) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp({ render: () => h(LeaveProposalList, { proposals }) });
  app.mount(host);
  mounted.push(app);
  await nextTick();
  return document.body;
}
const text = (body: HTMLElement) => (body.textContent ?? '').replace(/\s+/g, ' ');

describe('Vorschlagsliste der Urlaubstage', () => {
  it('nummeriert die Blöcke in der Reihenfolge des Backends, jeder mit Zeitraum, Preis und Erklärung', async () => {
    const body = await mount([
      p({ startDate: '2027-03-19', endDate: '2027-03-29', freeDays: 11, freeDaysPerLeaveDay: 2.2, holidaysUsed: 2,
        holidays: [{ date: '2027-03-26', name: 'Karfreitag' }, { date: '2027-03-29', name: 'Ostermontag' }], bridgeDays: ['2027-03-25'] }),
      p({ startDate: '2027-05-14', endDate: '2027-05-17', leaveDays: 1, freeDays: 4, freeDaysPerLeaveDay: 4, holidaysUsed: 1,
        holidays: [{ date: '2027-05-17', name: 'Pfingstmontag' }], bridgeDays: ['2027-05-14'], leaveDaysByYear: {} }),
    ]);
    const list = body.querySelector('ol[aria-label="Vorschläge"]');
    expect(list).not.toBeNull();
    const items = [...list!.querySelectorAll('li')];
    expect(items).toHaveLength(2);
    expect(text(items[0])).toContain(`${fd('2027-03-19')} – ${fd('2027-03-29', true)}`);
    expect(text(items[0])).toContain('5 Urlaubstage · 11 freie Tage · 2,20 je Urlaubstag');
    expect(text(items[0])).toContain(`Feiertage: Karfreitag (${fd('2027-03-26')}), Ostermontag (${fd('2027-03-29')}) · Brückentag: ${fd('2027-03-25')}`);
    expect(text(items[1])).toContain('1 Urlaubstag · 4 freie Tage · 4,00 je Urlaubstag');
    expect(text(items[1])).toContain(`Feiertage: Pfingstmontag (${fd('2027-05-17')})`);
    // die Nummer ist Zierde – die Liste selbst trägt die Reihenfolge
    expect(items[0].querySelector('[aria-hidden="true"]')?.textContent?.trim()).toBe('1');
    expect(items[1].querySelector('[aria-hidden="true"]')?.textContent?.trim()).toBe('2');
  });

  it('nennt bei einem Block ohne Feiertag und Brückentag nur den Zeitraum', async () => {
    const body = await mount([p({ startDate: '2027-09-04', endDate: '2027-09-12', holidays: [] })]);
    const item = body.querySelector('ol[aria-label="Vorschläge"] li')!;
    expect(text(item)).toContain(`${fd('2027-09-04')} – ${fd('2027-09-12', true)}`);
    expect(text(item)).toContain('5 Urlaubstage · 9 freie Tage');
    expect(text(item)).not.toContain('Feiertage');
    expect(text(item)).not.toContain('Brückentag');
  });

  it('sagt es deutlich, wenn kein Block mehr frei ist', async () => {
    const body = await mount([]);
    expect(body.querySelector('ol')).toBeNull();
    expect(text(body)).toContain('Kein Vorschlag – für diese Urlaubstage ist kein zusammenhängender Block mehr frei.');
  });
});
