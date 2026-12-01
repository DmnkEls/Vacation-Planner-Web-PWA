// Packlisten-Vorlagen (#50): Texte, Vorschau und Reihenfolge für die Anzeige – reine Funktionen, getrennt von der Oberfläche.
import type { PackingItemDto, PackingTemplateDto } from '../api/client';

/** Gleiche Grenzen wie das Backend (`PackingTemplate`). */
export const MAX_TEMPLATE_NAME = 80;
export const MAX_TEMPLATE_ITEM_TEXT = 255;

/** „3 Einträge“, „1 Eintrag“ oder „noch leer“. */
export function itemCountLabel(count: number): string {
  if (count === 0) return 'noch leer';
  return count === 1 ? '1 Eintrag' : `${count} Einträge`;
}

/** Die ersten Einträge als Vorschau: „Zelt, Schlafsack, Lampe, …“. */
export function templatePreview(template: PackingTemplateDto, max = 3): string {
  const texts = template.items.map((i) => i.text);
  return texts.length > max ? `${texts.slice(0, max).join(', ')}, …` : texts.join(', ');
}

/** IDs in neuer Reihenfolge, wenn `id` um eine Stelle wandert (die Liste kommt schon sortiert); null am Rand. */
export function movedItemOrder(items: { id: string }[], id: string, delta: -1 | 1): string[] | null {
  const ids = items.map((i) => i.id);
  const from = ids.indexOf(id);
  const to = from + delta;
  if (from < 0 || to < 0 || to >= ids.length) return null;
  [ids[from], ids[to]] = [ids[to], ids[from]];
  return ids;
}

/** Rückmeldung nach dem Anhängen: der Server liefert nur die Einträge, die neu dazugekommen sind. */
export function attachFeedback(created: PackingItemDto[]): string {
  if (!created.length) return 'Alles von der Vorlage stand schon auf der Liste.';
  return created.length === 1 ? `„${created[0].text}“ angehängt.` : `${itemCountLabel(created.length)} angehängt: ${created.map((i) => i.text).join(', ')}.`;
}

/** Vorschlag beim Ableiten aus einer Packliste: „Packliste 12.03.2027“ (immer mit führenden Nullen, unabhängig vom Gerät). */
export function suggestedTemplateName(isoDate: string): string {
  const d = new Date(`${isoOrToday(isoDate)}T12:00:00`);
  if (Number.isNaN(d.getTime())) return 'Meine Packliste';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `Packliste ${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()}`;
}
const isoOrToday = (iso: string) => (/^\d{4}-\d{2}-\d{2}$/.test(iso) ? iso : new Date().toISOString().slice(0, 10));
