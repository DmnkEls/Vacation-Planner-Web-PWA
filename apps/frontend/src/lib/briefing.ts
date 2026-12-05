// Reise-Briefing (#118): Darstellung der festen Länderdaten. Die Daten selbst kommen aus einer Tabelle im Backend.
import type { CountryFactsDto } from '../api/client';

export const TIPPING_LABELS: Record<CountryFactsDto['tipping'], string> = {
  NONE: 'Unüblich',
  INCLUDED: 'Im Preis enthalten',
  ROUND: 'Aufrunden',
  USUAL: 'Üblich, um 10 %',
  EXPECTED: 'Erwartet, 15–20 %',
};

/**
 * Braucht ein Gerät mit deutschem Stecker einen Adapter? Der Eurostecker (Typ C) passt in C, E, F, J, K, L und N;
 * Schukostecker (F) in E und F. Gibt es im Land eine dieser Dosen, reicht für flache Ladegeräte meist der Eurostecker.
 */
export function needsAdapter(plugs: string[]): boolean {
  return !plugs.some((p) => ['C', 'E', 'F', 'J', 'K', 'L', 'N'].includes(p));
}

export function plugLabel(facts: CountryFactsDto): string {
  const types = facts.plugs.length === 1 ? `Typ ${facts.plugs[0]}` : `Typen ${facts.plugs.join(', ')}`;
  return `${types} · ${facts.voltage} V · ${facts.frequency} Hz`;
}

/** Notrufnummern ohne Dopplung: „112“ oder „Polizei 110 · Rettung und Feuerwehr 119“. */
export function emergencyLabel(facts: CountryFactsDto): string {
  const { police, ambulance, fire, general } = facts;
  if (police === ambulance && ambulance === fire) return police;
  const parts: string[] = [];
  if (general && general !== police) parts.push(`Notruf ${general}`);
  parts.push(`Polizei ${police}`);
  if (ambulance === fire) parts.push(`Rettung und Feuerwehr ${ambulance}`);
  else parts.push(`Rettung ${ambulance}`, `Feuerwehr ${fire}`);
  return parts.join(' · ');
}
