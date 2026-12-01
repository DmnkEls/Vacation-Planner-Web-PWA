import { describe, expect, it } from 'vitest';
import { attachFeedback, itemCountLabel, movedItemOrder, suggestedTemplateName, templatePreview } from './packingTemplates';
import type { PackingTemplateDto } from '../api/client';

const template = (items: string[]): PackingTemplateDto => ({
  id: 't', name: 'Camping', items: items.map((text, position) => ({ id: `i${position}`, text, position })),
});

describe('packingTemplates', () => {
  it('zählt Einträge in lesbarer Form', () => {
    expect(itemCountLabel(0)).toBe('noch leer');
    expect(itemCountLabel(1)).toBe('1 Eintrag');
    expect(itemCountLabel(12)).toBe('12 Einträge');
  });

  it('zeigt die ersten drei Einträge und kündigt den Rest an', () => {
    expect(templatePreview(template([]))).toBe('');
    expect(templatePreview(template(['Zelt', 'Schlafsack']))).toBe('Zelt, Schlafsack');
    expect(templatePreview(template(['Zelt', 'Schlafsack', 'Lampe', 'Kocher']))).toBe('Zelt, Schlafsack, Lampe, …');
  });

  it('verschiebt einen Eintrag nur innerhalb der Liste', () => {
    const items = template(['a', 'b', 'c']).items;
    expect(movedItemOrder(items, 'i1', -1)).toEqual(['i1', 'i0', 'i2']);
    expect(movedItemOrder(items, 'i1', 1)).toEqual(['i0', 'i2', 'i1']);
    expect(movedItemOrder(items, 'i0', -1)).toBeNull();
    expect(movedItemOrder(items, 'i2', 1)).toBeNull();
  });

  it('sagt nach dem Anhängen, was neu dazugekommen ist', () => {
    expect(attachFeedback([])).toBe('Alles von der Vorlage stand schon auf der Liste.');
    expect(attachFeedback([{ id: 'x', text: 'Sonnencreme', checked: false, position: 1 }])).toBe('„Sonnencreme“ angehängt.');
    expect(attachFeedback([
      { id: 'x', text: 'Zelt', checked: false, position: 1 },
      { id: 'y', text: 'Lampe', checked: false, position: 2 },
    ])).toBe('2 Einträge angehängt: Zelt, Lampe.');
  });

  it('schlägt beim Ableiten einen Namen mit Datum vor', () => {
    expect(suggestedTemplateName('2027-03-12')).toMatch(/^Packliste \d{2}\.\d{2}\.2027$/);
    expect(suggestedTemplateName('')).toMatch(/^Packliste /);
  });
});
