/** Tabs der Leiste unten (#84) und welcher Tab zu einer Route gehört. */
export type TabId = 'trips' | 'now' | 'calendar' | 'more';

export const TABS: { id: TabId; label: string; to: string }[] = [
  { id: 'trips', label: 'Reisen', to: '/' },
  { id: 'now', label: 'Jetzt', to: '/jetzt' },
  { id: 'calendar', label: 'Kalender', to: '/calendar' },
  { id: 'more', label: 'Mehr', to: '/more' },
];

/** Aktiver Tab für einen Pfad; null auf Seiten ohne Tab-Leiste (Anmeldung, Einladung). */
export function tabFor(path: string): TabId | null {
  if (path === '/login' || path.startsWith('/join/')) return null;
  if (path === '/jetzt' || /^\/trips\/[^/]+\/heute$/.test(path)) return 'now';
  if (path === '/calendar') return 'calendar';
  // Fristen liegen unter „Mehr“, nicht mehr als eigener Tab
  if (path === '/more' || path === '/leave' || path === '/packing-templates' || path === '/deadlines') return 'more';
  return 'trips'; // Startseite und alles unter /trips/…
}
