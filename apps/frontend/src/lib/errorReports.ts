import type { App } from 'vue';
import type { Router } from 'vue-router';

// Fehlerberichte der App an Sentry (ADR-0027). Der Schlüssel (DSN) kommt beim Start vom Backend
// (/api/v1/client-config), damit kein eigenes Image und keine eigene Variable nötig ist. Ohne DSN, im Mock-Modus
// und offline bleibt alles aus; das SDK wird erst dann nachgeladen.
// Keine Nutzerdaten: keine IP, keine Kopfzeilen, keine Eingaben; IDs in Pfaden werden ersetzt.

interface ClientConfig {
  sentryDsn: string | null;
  environment: string | null;
  release: string | null;
}

type SentryApi = typeof import('@sentry/vue');
let sentry: SentryApi | null = null;

/** Pfade ohne IDs, damit gleiche Fehler zusammenfallen und nichts Persönliches mitgeht. */
export function scrubPath(path: string): string {
  return path
    .split('?')[0]
    .replace(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi, ':id')
    .replace(/\/\d+(?=\/|$)/g, '/:n');
}

export async function startErrorReports(app: App, router: Router, fetchConfig: () => Promise<ClientConfig | null>): Promise<void> {
  let config: ClientConfig | null = null;
  try {
    config = await fetchConfig();
  } catch {
    return; // offline oder Backend startet gerade – dann eben ohne Berichte
  }
  if (!config?.sentryDsn) return;
  const Sentry = await import('@sentry/vue');
  Sentry.init({
    app,
    dsn: config.sentryDsn,
    environment: config.environment ?? undefined,
    release: config.release ?? undefined,
    sendDefaultPii: false,
    tracesSampleRate: 0,
    integrations: [],
    initialScope: { tags: { part: 'app' } },
    beforeSend(event) {
      if (event.request?.url) event.request.url = scrubPath(new URL(event.request.url).pathname);
      delete event.request?.headers;
      delete event.request?.cookies;
      delete event.user;
      return event;
    },
    beforeBreadcrumb(crumb) {
      // Eingaben und Konsolentexte können Persönliches enthalten
      if (crumb.category === 'ui.input' || crumb.category === 'console') return null;
      if (crumb.data && typeof crumb.data.url === 'string') crumb.data.url = scrubPath(crumb.data.url);
      if (crumb.category === 'navigation' && crumb.data) {
        for (const k of ['from', 'to']) if (typeof crumb.data[k] === 'string') crumb.data[k] = scrubPath(crumb.data[k]);
      }
      return crumb;
    },
  });
  router.afterEach((to) => Sentry.setTag('page', String(to.name ?? scrubPath(to.path))));
  sentry = Sentry;
}

/**
 * Antworten des Servers ab 500 melden – das sind die „Fehler 502“, die man sonst nur auf dem Handy sieht.
 * 4xx sind Eingabe- oder Rechtefragen und gehören nicht hierher.
 */
export function reportApiError(method: string, path: string, status: number): void {
  if (!sentry || status < 500) return;
  const where = `${method} ${scrubPath(path)}`;
  sentry.captureMessage(`API ${status}: ${where}`, {
    level: status === 502 || status === 503 || status === 504 ? 'warning' : 'error',
    fingerprint: ['api', String(status), where],
    tags: { status: String(status) },
  });
}
