// Mock für die Packlisten-Vorlagen (#50): private Vorlagen im Speicher mit denselben Regeln und Meldungen wie
// das Backend (ADR-0026): Name bis 80 Zeichen, höchstens 100 Einträge je Vorlage, keine Doppelten (Groß-/Kleinschreibung
// und Leerraum egal), Anhängen legt Kopien ohne Doppelte ans Listenende, Standard-Vorlagen befüllen neue Reisen.
import type { PackingItemDto, PackingTemplateDto, PackingTemplateItemDto } from '../api/client';

export const MAX_TEMPLATES = 50;
export const MAX_ITEMS = 100;
export const MAX_NAME_LENGTH = 80;
export const MAX_TEXT_LENGTH = 255;

export const packingTemplates: PackingTemplateDto[] = [
  {
    id: 'tpl-camping', name: 'Camping', items: [
      { id: 'ti1', text: 'Zelt', position: 0 }, { id: 'ti2', text: 'Schlafsack', position: 1 }, { id: 'ti3', text: 'Lampe', position: 2 },
    ],
  },
  {
    id: 'tpl-hand', name: 'Handgepäck', items: [
      { id: 'ti4', text: 'Reisepass', position: 0 }, { id: 'ti5', text: 'Ladekabel', position: 1 },
    ],
  },
];
/** Reihenfolge zählt: die erste Vorlage zuerst. */
export const packingTemplateDefaults: string[] = ['tpl-hand'];

let seq = 100;
const nextId = (prefix: string) => `${prefix}${++seq}`;

/** Vergleichsschlüssel wie im Backend (`PackingText.same`): Groß-/Kleinschreibung und Leerraum egal. */
export const textKey = (text: string) => text.trim().split(/\s+/).join(' ').toLowerCase();
/** Bereinigter Text: gekürzt, Leerraum zusammengefasst – so speichert das Backend. */
export const cleanText = (text: string) => text.trim().split(/\s+/).join(' ');

const fail = (msg: string): never => { throw new Error(msg); };

function checkedName(name: unknown): string {
  const clean = cleanText(String(name ?? ''));
  if (!clean) fail('Die Vorlage braucht einen Namen.');
  if (clean.length > MAX_NAME_LENGTH) fail(`Der Name darf höchstens ${MAX_NAME_LENGTH} Zeichen lang sein.`);
  return clean;
}

function checkedText(text: unknown): string {
  const clean = cleanText(String(text ?? ''));
  if (!clean) fail('Der Eintrag darf nicht leer sein.');
  if (clean.length > MAX_TEXT_LENGTH) fail(`Der Eintrag darf höchstens ${MAX_TEXT_LENGTH} Zeichen lang sein.`);
  return clean;
}

export function templateById(id: string): PackingTemplateDto {
  return packingTemplates.find((t) => t.id === id) ?? fail('Packlisten-Vorlage nicht gefunden: ' + id);
}

function itemById(template: PackingTemplateDto, itemId: string): PackingTemplateItemDto {
  return template.items.find((i) => i.id === itemId) ?? fail('Vorlagen-Eintrag nicht gefunden: ' + itemId);
}

/** Neue Einträge mit fortlaufender Position; schon vorhandene Texte (nach `textKey`) werden übersprungen. */
function withItems(template: PackingTemplateDto, texts: string[]): void {
  const have = new Set(template.items.map((i) => textKey(i.text)));
  for (const raw of texts) {
    const text = checkedText(raw);
    if (have.has(textKey(text))) continue;
    if (template.items.length >= MAX_ITEMS) fail(`Mehr als ${MAX_ITEMS} Einträge passen nicht in eine Vorlage – entferne zuerst einen.`);
    have.add(textKey(text));
    template.items.push({ id: nextId('ti'), text, position: template.items.length });
  }
}

export function createTemplate(name: unknown, texts: string[] = []): PackingTemplateDto {
  const clean = checkedName(name);
  if (packingTemplates.length >= MAX_TEMPLATES) fail(`Mehr als ${MAX_TEMPLATES} Vorlagen passen nicht – lösche zuerst eine.`);
  const template: PackingTemplateDto = { id: nextId('tpl'), name: clean, items: [] };
  withItems(template, texts);
  packingTemplates.push(template);
  return template;
}

export function renameTemplate(id: string, name: unknown): PackingTemplateDto {
  const template = templateById(id);
  template.name = checkedName(name);
  return template;
}

/** Löschen verändert keine Reise: deren Einträge sind Kopien. Eine Standard-Auswahl fällt mit weg. */
export function deleteTemplate(id: string): void {
  templateById(id);
  packingTemplates.splice(packingTemplates.indexOf(templateById(id)), 1);
  const at = packingTemplateDefaults.indexOf(id);
  if (at >= 0) packingTemplateDefaults.splice(at, 1);
}

export function addItem(id: string, text: unknown): PackingTemplateItemDto {
  const template = templateById(id);
  const clean = checkedText(text);
  if (template.items.some((i) => textKey(i.text) === textKey(clean))) fail('Dieser Eintrag steht schon in der Vorlage.');
  withItems(template, [clean]);
  return template.items[template.items.length - 1];
}

export function renameItem(id: string, itemId: string, text: unknown): PackingTemplateItemDto {
  const template = templateById(id);
  const item = itemById(template, itemId);
  const clean = checkedText(text);
  if (template.items.some((i) => i.id !== itemId && textKey(i.text) === textKey(clean))) fail('Dieser Eintrag steht schon in der Vorlage.');
  item.text = clean;
  return item;
}

export function removeItem(id: string, itemId: string): void {
  const template = templateById(id);
  itemById(template, itemId);
  template.items = template.items.filter((i) => i.id !== itemId);
  template.items.forEach((i, index) => { i.position = index; });
}

export function reorder(id: string, itemIds: unknown): PackingTemplateItemDto[] {
  const template = templateById(id);
  const ids = Array.isArray(itemIds) ? itemIds.map(String) : fail('Die Reihenfolge passt nicht zu den Einträgen der Vorlage – bitte neu laden.');
  const same = ids.length === template.items.length && template.items.every((i) => ids.includes(i.id));
  if (!same || new Set(ids).size !== ids.length) fail('Die Reihenfolge passt nicht zu den Einträgen der Vorlage – bitte neu laden.');
  template.items = ids.map((itemId, index) => ({ ...template.items.find((i) => i.id === itemId)!, position: index }));
  return template.items;
}

export function saveDefaults(ids: unknown): string[] {
  const list = Array.isArray(ids) ? ids.map(String) : fail('defaultTemplateIds fehlt.');
  list.forEach((id) => templateById(id));
  packingTemplateDefaults.splice(0, packingTemplateDefaults.length, ...list);
  return [...packingTemplateDefaults];
}

/** Hängt eine Vorlage an eine Packliste: Kopien der fehlenden Einträge ans Ende; liefert nur die neuen. */
export function attachTemplate(templateId: string, list: PackingItemDto[]): PackingItemDto[] {
  const template = templateById(templateId);
  const have = new Set(list.map((i) => textKey(i.text)));
  const created: PackingItemDto[] = [];
  let position = list.reduce((max, i) => Math.max(max, i.position ?? 0), -1) + 1;
  for (const item of template.items) {
    if (have.has(textKey(item.text))) continue;
    have.add(textKey(item.text));
    created.push({ id: nextId('p'), text: item.text, checked: false, position: position++ });
  }
  list.push(...created);
  return created;
}

/** Macht aus einer Packliste eine neue Vorlage – ohne Doppelte, in der Reihenfolge der Liste. */
export function deriveTemplate(name: unknown, list: PackingItemDto[]): PackingTemplateDto {
  return createTemplate(name, list.map((i) => i.text));
}

/** Packliste einer neuen Reise: die Standard-Vorlagen in der gewählten Reihenfolge, ohne Doppelte. */
export function packingWithDefaults(): PackingItemDto[] {
  const list: PackingItemDto[] = [];
  for (const id of packingTemplateDefaults) attachTemplate(id, list);
  return list;
}
