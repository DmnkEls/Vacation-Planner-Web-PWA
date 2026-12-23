import { sectionTitle } from './tripSections';

export const APP_NAME = 'Vacation Planner';

/** Titel im Browser-Tab und im Verlauf, z. B. „Kosten · Portugal 2027“. Das Wichtigste steht vorn, Tabs sind schmal. */
export function pageTitle(route: { name?: unknown; meta?: { title?: unknown } }, tripTitle?: string | null): string {
  const name = typeof route.name === 'string' ? route.name : '';
  if (name === 'trip' || name.startsWith('trip-')) {
    const section = name === 'trip-today' ? 'Heute' : sectionTitle(name);
    return [section, tripTitle ?? (section ? null : 'Reise'), tripTitle ? null : APP_NAME].filter(Boolean).join(' · ');
  }
  return typeof route.meta?.title === 'string' ? `${route.meta.title} · ${APP_NAME}` : APP_NAME;
}
