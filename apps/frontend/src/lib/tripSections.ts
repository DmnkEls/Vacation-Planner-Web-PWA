/** Bereiche einer Reise (#85): Reihenfolge der Liste auf der Übersicht und Titel der Unterseiten. */
export const TRIP_SECTIONS = [
  { name: 'trip-costs', label: 'Kosten', sub: 'Ausgaben, Kostenpositionen und Ausgleich' },
  { name: 'trip-accommodation', label: 'Unterkunft', sub: 'Optionen vergleichen und buchen' },
  { name: 'trip-routes', label: 'Strecken', sub: 'Anreise, unterwegs und Abreise' },
  { name: 'trip-activities', label: 'Aktivitäten', sub: 'Tagesplan und Ideen' },
  { name: 'trip-map', label: 'Karte', sub: 'Orte, Ideen und Wege je Tag' },
  { name: 'trip-packing', label: 'Packliste', sub: 'Was mitkommt' },
  { name: 'trip-deadlines', label: 'Fristen', sub: 'Zahlungen, Storno, Check-in' },
  { name: 'trip-people', label: 'Personen', sub: 'Mitreisende und Einladungen' },
] as const;

export type TripSectionName = (typeof TRIP_SECTIONS)[number]['name'];

/** Titel einer Unterseite; null für die Übersicht. */
export function sectionTitle(routeName: unknown): string | null {
  return TRIP_SECTIONS.find((s) => s.name === routeName)?.label ?? null;
}

/** Gruppen auf der Reise-Übersicht (#menu): nur die Gruppennamen sind zu sehen, die Bereiche klappen auf Tipp auf. */
export const TRIP_GROUPS: { id: string; label: string; names: TripSectionName[] }[] = [
  { id: 'plan', label: 'Planen', names: ['trip-accommodation', 'trip-routes', 'trip-activities'] },
  { id: 'money', label: 'Geld', names: ['trip-costs', 'trip-deadlines'] },
  { id: 'pack', label: 'Mitnehmen', names: ['trip-packing', 'trip-people'] },
];
