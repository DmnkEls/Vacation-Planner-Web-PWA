import { config } from '../config';
import { refreshIfNeeded, token } from '../auth/keycloak';

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  await refreshIfNeeded();
  const headers = new Headers(init.headers);
  headers.set('Authorization', `Bearer ${token()}`);
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  const res = await fetch(`${config.apiBaseUrl}${path}`, { ...init, headers });
  if (res.status === 204) return undefined as T;
  if (!res.ok) {
    const text = await res.text().catch(() => '');
    throw new Error(`${res.status} ${res.statusText} – ${text}`);
  }
  if (res.status === 204 || res.headers.get('content-length') === '0') return undefined as T;
  return (await res.json()) as T;
}

export interface TripDto {
  id: string;
  title: string;
  destination?: string;
  startDate?: string;
  endDate?: string;
  status: 'DRAFT' | 'PUBLISHED';
  currency: string;
  organizerId: string;
  paymentTerms: {
    depositAmount?: number | null;
    depositPercent?: number | null;
    depositDueDate?: string | null;
    balanceAmount?: number | null;
    balanceDueDate?: string | null;
  };
}

export interface SavingsPlanDto {
  id: string;
  tripId: string;
  userId: string;
  targetAmount: number;
  deadline: string;
  monthlyRate: number;
  currency: string;
  savedAmount: number;
  remaining: number;
  progress: number;
  goalReached: boolean;
}

export const api = {
  listTrips: () => request<TripDto[]>('/api/v1/trips'),
  createTrip: (body: Partial<TripDto>) =>
    request<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify(body) }),
  deleteTrip: (id: string) => request<void>(`/api/v1/trips/${id}`, { method: 'DELETE' }),
  getSavings: (tripId: string) => request<SavingsPlanDto | void>(`/api/v1/trips/${tripId}/savings-plan`),
  upsertSavings: (tripId: string, body: { targetAmount: number; deadline: string }) =>
    request<SavingsPlanDto>(`/api/v1/trips/${tripId}/savings-plan`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  recordSavings: (planId: string, amount: number) =>
    request<SavingsPlanDto>(`/api/v1/savings-plans/${planId}/records`, {
      method: 'POST',
      body: JSON.stringify({ amount }),
    }),
};
