import { api } from '../api/client';

/** Enthält der Name Zeichen aus einer anderen Schrift als lateinisch (z. B. Kanji, Kana, Kyrillisch)? */
const FOREIGN_SCRIPT = /[^\x00-\x7FÀ-ɏ\s\d\p{P}]/u;

export function needsTranslation(name: string): boolean {
  return FOREIGN_SCRIPT.test(name);
}

/**
 * Titel für Aktivität und Karte: „Übersetzung (Original)“, damit man beides sieht. Ohne lesbaren Namen aus OSM
 * fragt die App das Backend (Wikidata, sonst feste Umschrift); weiß es nichts, bleibt der Originalname.
 */
export async function titleWithTranslation(name: string, readable?: string | null): Promise<string> {
  if (readable && readable !== name) return `${readable} (${name})`.slice(0, 200);
  if (!needsTranslation(name)) return name;
  try {
    const { translation } = await api.translatePlaceName(name);
    return translation && translation !== name ? `${translation} (${name})`.slice(0, 200) : name;
  } catch {
    return name;
  }
}
