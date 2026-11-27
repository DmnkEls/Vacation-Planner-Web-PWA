// Mock-Backend im Browser (VITE_AUTH_MODE=mock): Beispieldaten für Entwicklung und Screenshots.
// Trip „t1": ich bin Owner · Trip „t2": ich bin nur Betrachter.
import type {
  BalanceDto, ExpenseDto, InvitationDto, MeDto, PackingItemDto, ParticipantDto, Role, SavingsPlanDto,
  SettlementDto, TripDto, TripStatus,
} from '../api/client';
import { nextStatuses } from '../lib/tripStatus';

const ME = 'u-anna';
const NAMES: Record<string, string> = { 'u-anna': 'Anna Keller', 'u-ben': 'Ben Roth', 'u-clara': 'Clara Vogt' };

function plusDays(n: number): string {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const trips: TripDto[] = [
  {
    id: 't1', title: 'Portugal 2027', destination: 'Algarve, Portugal', latitude: 37.0194, longitude: -7.9304, startDate: plusDays(64), endDate: plusDays(78),
    status: 'PLANNED', currency: 'EUR', organizerId: ME,
    paymentTerms: { depositAmount: 300, depositPercent: 20, depositDueDate: plusDays(20), balanceAmount: 1200, balanceDueDate: plusDays(50) },
  },
  {
    id: 't2', title: 'Wochenende in Wien', destination: 'Wien, Österreich', latitude: 48.2085, longitude: 16.3721, startDate: plusDays(12), endDate: plusDays(14),
    status: 'IDEA', currency: 'EUR', organizerId: 'u-ben', paymentTerms: {},
  },
];
const participants: Record<string, ParticipantDto[]> = {
  t1: [
    { tripId: 't1', userId: ME, role: 'OWNER', displayName: NAMES[ME] },
    { tripId: 't1', userId: 'u-ben', role: 'EDITOR', displayName: NAMES['u-ben'] },
    { tripId: 't1', userId: 'u-clara', role: 'VIEWER', displayName: NAMES['u-clara'] },
  ],
  t2: [
    { tripId: 't2', userId: 'u-ben', role: 'OWNER', displayName: NAMES['u-ben'] },
    { tripId: 't2', userId: ME, role: 'VIEWER', displayName: NAMES[ME] },
  ],
};
const expenses: Record<string, ExpenseDto[]> = {
  t1: [
    { id: 'e1', payerId: ME, amount: 420, description: 'Ferienhaus Anzahlung', date: plusDays(-10), participants: [ME, 'u-ben', 'u-clara'] },
    { id: 'e2', payerId: 'u-ben', amount: 96.5, description: 'Mietwagen', date: plusDays(-4), participants: [ME, 'u-ben'] },
  ],
  t2: [],
};
const packing: Record<string, PackingItemDto[]> = {
  t1: [
    { id: 'p1', text: 'Reisepass', checked: true },
    { id: 'p2', text: 'Sonnencreme', checked: true },
    { id: 'p3', text: 'Badesachen', checked: false },
    { id: 'p4', text: 'Ladekabel', checked: false },
  ],
  t2: [],
};
const savings: Record<string, SavingsPlanDto> = {
  t1: {
    id: 's1', tripId: 't1', userId: ME, targetAmount: 1500, deadline: plusDays(50), monthlyRate: 375,
    currency: 'EUR', savedAmount: 600, remaining: 900, progress: 0.4, goalReached: false,
  },
};
let seq = 100;

function balances(tripId: string): BalanceDto[] {
  const map = new Map<string, number>();
  for (const e of expenses[tripId] ?? []) {
    map.set(e.payerId, (map.get(e.payerId) ?? 0) + e.amount);
    for (const p of e.participants) map.set(p, (map.get(p) ?? 0) - e.amount / e.participants.length);
  }
  return [...map.entries()].map(([userId, b]) => ({ userId, balance: Math.round(b * 100) / 100 }));
}

function settlements(tripId: string): SettlementDto[] {
  const b = balances(tripId).map((x) => ({ ...x }));
  const out: SettlementDto[] = [];
  const debtors = b.filter((x) => x.balance < -0.004).sort((x, y) => x.balance - y.balance);
  const creditors = b.filter((x) => x.balance > 0.004).sort((x, y) => y.balance - x.balance);
  let i = 0, j = 0;
  while (i < debtors.length && j < creditors.length) {
    const amount = Math.min(-debtors[i].balance, creditors[j].balance);
    out.push({ from: debtors[i].userId, to: creditors[j].userId, amount: Math.round(amount * 100) / 100 });
    debtors[i].balance += amount;
    creditors[j].balance -= amount;
    if (debtors[i].balance > -0.004) i++;
    if (creditors[j].balance < 0.004) j++;
  }
  return out;
}

const fail = (msg: string): never => { throw new Error(msg); };

export async function mockRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  await new Promise((r) => setTimeout(r, 60));
  const method = (init.method ?? 'GET').toUpperCase();
  const body = init.body ? JSON.parse(String(init.body)) : {};
  let m: RegExpMatchArray | null;
  // Wie über HTTP: Aufrufer bekommen Kopien, keine gemeinsamen Objekte (sonst sieht Vue Änderungen nicht).
  const ok = (v: unknown) => (v === undefined ? undefined : structuredClone(v)) as T;

  if (path === '/api/v1/me') {
    return ok({ userId: ME, displayName: NAMES[ME], email: 'anna@example.com' } satisfies MeDto);
  }
  if (path === '/api/v1/trips' && method === 'GET') return ok(trips);
  if (path === '/api/v1/trips' && method === 'POST') {
    const trip: TripDto = { id: `t${++seq}`, status: 'IDEA', currency: 'EUR', organizerId: ME, paymentTerms: {}, ...body };
    trips.unshift(trip);
    participants[trip.id] = [{ tripId: trip.id, userId: ME, role: 'OWNER', displayName: NAMES[ME] }];
    expenses[trip.id] = []; packing[trip.id] = [];
    return ok(trip);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    if (method === 'GET') return ok(trip);
    if (method === 'PUT') {
      const { confirmPeriodChange, ...rest } = body as Record<string, unknown>;
      void confirmPeriodChange;
      Object.assign(trip, rest);
      return ok(trip);
    }
    if (method === 'DELETE') { trips.splice(trips.indexOf(trip), 1); return ok(undefined); }
  }
  // Statusmodell (#15): gleiche Regeln wie das Backend
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/status$/))) {
    const trip = trips.find((x) => x.id === m![1]) ?? fail('Trip nicht gefunden.');
    const status = body.status as TripStatus;
    if (!nextStatuses(trip.status).includes(status)) {
      fail(`Wechsel von ${trip.status} zu ${status} ist nicht erlaubt.`);
    }
    if ((status === 'RESERVED' || status === 'PLANNED') && !(trip.startDate && trip.endDate)) {
      fail('Reservieren geht erst mit einem Zeitraum (Start und Ende).');
    }
    if (status === 'BOOKED') fail('Buchen geht erst mit mindestens einer Unterkunft oder Strecke.');
    trip.status = status;
    return ok(trip);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/participants(?:\/([^/]+))?$/))) {
    const list = participants[m[1]] ?? [];
    if (method === 'GET') return ok(list);
    const p = list.find((x) => x.userId === m![2]);
    if (method === 'PUT' && p) { p.role = body.role as Role; return ok(p); }
    if (method === 'DELETE' && p) { list.splice(list.indexOf(p), 1); return ok(undefined); }
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/invitations$/))) {
    return ok({ token: 'demo-token-abc123', role: body.role, expiresAt: new Date(Date.now() + 7 * 864e5).toISOString() } satisfies InvitationDto);
  }
  if (path.startsWith('/api/v1/invitations/')) return ok({ tripId: 't1' });
  if (method === 'DELETE' && (m = path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses\/([^/]+)$/))) {
    const list = expenses[m[1]] ?? [];
    const i = list.findIndex((x) => x.id === m![2]);
    if (i < 0) fail('Ausgabe nicht gefunden.');
    list.splice(i, 1);
    return ok(undefined);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/expenses(\/balances|\/settlements)?$/))) {
    if (m[2] === '/balances') return ok(balances(m[1]));
    if (m[2] === '/settlements') return ok(settlements(m[1]));
    if (method === 'POST') {
      const e: ExpenseDto = {
        id: `e${++seq}`, payerId: body.payerId ?? ME, amount: body.amount, description: body.description,
        date: plusDays(0), participants: body.participants,
      };
      (expenses[m[1]] ??= []).unshift(e);
      return ok(e);
    }
    return ok(expenses[m[1]] ?? []);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/packing(?:\/([^/]+)(\/toggle)?)?$/))) {
    const list = (packing[m[1]] ??= []);
    if (method === 'POST' && !m[2]) { const it = { id: `p${++seq}`, text: body.text, checked: false }; list.push(it); return ok(it); }
    const it = list.find((x) => x.id === m![2]);
    if (it && m[3]) { it.checked = !it.checked; return ok(it); }
    if (it && method === 'DELETE') { list.splice(list.indexOf(it), 1); return ok(undefined); }
    return ok(list);
  }
  if ((m = path.match(/^\/api\/v1\/trips\/([^/]+)\/savings-plan$/))) {
    if (method === 'POST') {
      const target = Number(body.targetAmount);
      savings[m[1]] = {
        id: `s${++seq}`, tripId: m[1], userId: ME, targetAmount: target, deadline: body.deadline, monthlyRate: Math.round(target / 6),
        currency: 'EUR', savedAmount: 0, remaining: target, progress: 0, goalReached: false,
      };
    }
    return ok(savings[m[1]]);
  }
  if ((m = path.match(/^\/api\/v1\/savings-plans\/([^/]+)\/records$/))) {
    const plan = Object.values(savings).find((s) => s.id === m![1]) ?? fail('Plan nicht gefunden.');
    plan.savedAmount += Number(body.amount);
    plan.remaining = Math.max(0, plan.targetAmount - plan.savedAmount);
    plan.progress = Math.min(1, plan.savedAmount / plan.targetAmount);
    plan.goalReached = plan.savedAmount >= plan.targetAmount;
    return ok(plan);
  }
  return fail(`Mock: ${method} ${path} nicht implementiert`);
}
