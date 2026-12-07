import { describe, expect, it, vi } from 'vitest';

vi.mock('../api/client', () => ({
  api: { translatePlaceName: vi.fn(async (name: string) => (name === '上島珈琲店' ? { translation: 'Ueshima Coffee' } : {})) },
}));

import { needsTranslation, titleWithTranslation } from './placeNames';

describe('needsTranslation', () => {
  it('erkennt fremde Schriften, lässt lateinische Namen in Ruhe', () => {
    expect(needsTranslation('上島珈琲店')).toBe(true);
    expect(needsTranslation('Καφενείο')).toBe(true);
    expect(needsTranslation('Café de Flore')).toBe(false);
    expect(needsTranslation("Joe's Diner 24")).toBe(false);
  });
});

describe('titleWithTranslation', () => {
  it('nimmt den lesbaren Namen aus OSM, wenn er da ist', async () => {
    expect(await titleWithTranslation('上島珈琲店', 'Ueshima Coffee Store')).toBe('Ueshima Coffee Store (上島珈琲店)');
  });

  it('fragt bei fremder Schrift ohne OSM-Namen nach einer Übersetzung', async () => {
    expect(await titleWithTranslation('上島珈琲店')).toBe('Ueshima Coffee (上島珈琲店)');
  });

  it('bleibt beim Originalnamen, wenn nichts kommt', async () => {
    expect(await titleWithTranslation('Café de Flore')).toBe('Café de Flore');
    expect(await titleWithTranslation('新宿')).toBe('新宿');
  });
});
