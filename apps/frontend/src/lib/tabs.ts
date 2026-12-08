/** Tabs der Leiste unten (#84) und welcher Tab zu einer Route gehört. */
export type TabId = 'trips' | 'calendar' | 'deadlines' | 'more';

export const TABS: { id: TabId; label: string; to: string }[] = [
  { id: 'trips', label: 'Reisen', to: '/' },
  { id: 'calendar', label: 'Kalender', to: '/calendar' },
  { id: 'deadlines', label: 'Fristen', to: '/deadlines' },
  { id: 'more', label: 'Mehr', to: '/more' },
];

/** Aktiver Tab für einen Pfad; null auf Seiten ohne Tab-Leiste (Anmeldung, Einladung). */
export function tabFor(path: string): TabId | null {
  if (path === '/login' || path.startsWith('/join/')) return null;
  if (path === '/calendar') return 'calendar';
  if (path === '/deadlines') return 'deadlines';
  if (path === '/more' || path === '/leave' || path === '/packing-templates') return 'more';
  return 'trips'; // Startseite und alles unter /trips/…
}
