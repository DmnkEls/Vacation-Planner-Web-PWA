import { describe, expect, it, vi } from 'vitest';

const sentry = vi.hoisted(() => ({ init: vi.fn(), setTag: vi.fn(), captureMessage: vi.fn() }));
vi.mock('@sentry/vue', () => sentry);
import { scrubPath } from './errorReports';

describe('Fehlerberichte', () => {
  it('ersetzt IDs und entfernt Abfragen', () => {
    expect(scrubPath('/api/v1/trips/3f1c2a9e-1234-4abc-9def-0123456789ab/routes?x=1')).toBe('/api/v1/trips/:id/routes');
    expect(scrubPath('/api/v1/notifications/42')).toBe('/api/v1/notifications/:n');
  });
});

describe('Fehlerberichte starten', () => {
  it('bleibt ohne Schlüssel, offline und bei Fehlern aus', async () => {
    vi.resetModules();
    sentry.init.mockReset();
    sentry.captureMessage.mockReset();
    const { startErrorReports, reportApiError } = await import('./errorReports');
    const router = { afterEach: vi.fn() } as never;

    await startErrorReports({} as never, router, async () => { throw new Error('offline'); });
    await startErrorReports({} as never, router, async () => null);
    await startErrorReports({} as never, router, async () => ({ sentryDsn: null, environment: null, release: null }));
    expect(sentry.init).not.toHaveBeenCalled();

    reportApiError('GET', '/api/v1/trips', 500);
    expect(sentry.captureMessage).not.toHaveBeenCalled();
  });

  it('meldet Serverfehler ohne persönliche Daten und lässt 4xx weg', async () => {
    vi.resetModules();
    sentry.init.mockReset();
    sentry.setTag.mockReset();
    sentry.captureMessage.mockReset();
    const { startErrorReports, reportApiError } = await import('./errorReports');
    let after: ((to: { name?: string; path: string }) => void) | undefined;
    const router = { afterEach: (fn: typeof after) => { after = fn; } } as never;

    await startErrorReports({} as never, router, async () => ({ sentryDsn: 'https://k@example.org/1', environment: 'test', release: '1' }));
    expect(sentry.init).toHaveBeenCalledOnce();
    const options = sentry.init.mock.calls[0][0] as Record<string, (arg: never) => unknown> & { sendDefaultPii: boolean };
    expect(options.sendDefaultPii).toBe(false);

    const id = '3f2b1c4d-1111-2222-3333-444455556666';
    const event = options.beforeSend({
      request: { url: `https://app.example.org/trips/${id}/costs?x=1`, headers: { a: 'b' }, cookies: { c: 'd' } },
      user: { ip_address: '1.2.3.4' },
    } as never) as { request: Record<string, unknown>; user?: unknown };
    expect(event.request.url).toBe('/trips/:id/costs');
    expect(event.request.headers).toBeUndefined();
    expect(event.request.cookies).toBeUndefined();
    expect(event.user).toBeUndefined();

    expect(options.beforeBreadcrumb({ category: 'ui.input' } as never)).toBeNull();
    expect(options.beforeBreadcrumb({ category: 'console' } as never)).toBeNull();
    const nav = options.beforeBreadcrumb({ category: 'navigation', data: { from: `/trips/${id}`, to: '/trips/42/routes' } } as never) as { data: Record<string, string> };
    expect(nav.data).toEqual({ from: '/trips/:id', to: '/trips/:n/routes' });
    const xhr = options.beforeBreadcrumb({ category: 'xhr', data: { url: `/api/v1/trips/${id}` } } as never) as { data: Record<string, string> };
    expect(xhr.data.url).toBe('/api/v1/trips/:id');

    after!({ name: 'trip-costs', path: '/x' });
    after!({ path: `/trips/${id}` });
    expect(sentry.setTag).toHaveBeenCalledWith('page', 'trip-costs');
    expect(sentry.setTag).toHaveBeenCalledWith('page', '/trips/:id');

    reportApiError('GET', `/api/v1/trips/${id}`, 404);
    expect(sentry.captureMessage).not.toHaveBeenCalled();
    reportApiError('GET', `/api/v1/trips/${id}`, 502);
    reportApiError('POST', '/api/v1/trips', 500);
    expect(sentry.captureMessage).toHaveBeenNthCalledWith(1, 'API 502: GET /api/v1/trips/:id', expect.objectContaining({ level: 'warning' }));
    expect(sentry.captureMessage).toHaveBeenNthCalledWith(2, 'API 500: POST /api/v1/trips', expect.objectContaining({ level: 'error' }));
  });
});
