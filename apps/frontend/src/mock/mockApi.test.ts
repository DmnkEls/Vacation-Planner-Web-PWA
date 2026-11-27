import { describe, expect, it } from 'vitest';
import { mockRequest } from './mockApi';
import type { TripDto } from '../api/client';

const post = (path: string, body: unknown) => mockRequest(path, { method: 'POST', body: JSON.stringify(body) });
const put = (path: string, body: unknown) => mockRequest(path, { method: 'PUT', body: JSON.stringify(body) });

describe('Mock-Backend: Statusmodell', () => {
  it('legt eine Idee an und wechselt den Status nur entlang des Modells', async () => {
    const trip = await mockRequest<TripDto>('/api/v1/trips', { method: 'POST', body: JSON.stringify({ title: 'Nur eine Idee' }) });
    expect(trip.status).toBe('IDEA');

    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' })).rejects.toThrow('Zeitraum');
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'BOOKED' })).rejects.toThrow('nicht erlaubt');

    const reserved = await (async () => {
      await put(`/api/v1/trips/${trip.id}`, { title: 'Nur eine Idee', startDate: '2027-05-01', endDate: '2027-05-05' });
      return mockRequest<TripDto>(`/api/v1/trips/${trip.id}/status`, { method: 'POST', body: JSON.stringify({ status: 'RESERVED' }) });
    })();
    expect(reserved.status).toBe('RESERVED');
    // die Stammdaten bleiben beim Statuswechsel erhalten
    expect(reserved.startDate).toBe('2027-05-01');
    await expect(post(`/api/v1/trips/${trip.id}/status`, { status: 'RESERVED' })).rejects.toThrow('nicht erlaubt');
  });
});
