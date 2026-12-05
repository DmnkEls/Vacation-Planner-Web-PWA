import { describe, expect, it } from 'vitest';
import type { CountryFactsDto } from '../api/client';
import { emergencyLabel, needsAdapter, plugLabel } from './briefing';

const facts = (over: Partial<CountryFactsDto>): CountryFactsDto => ({
  code: 'JP', plugs: ['A', 'B'], voltage: '100', frequency: '50/60', general: null, police: '110', ambulance: '119',
  fire: '119', tipping: 'NONE', tippingNote: 'Unüblich.', ...over,
});

describe('briefing', () => {
  it('erkennt, wann ein Adapter nötig ist', () => {
    expect(needsAdapter(['A', 'B'])).toBe(true);
    expect(needsAdapter(['G'])).toBe(true);
    expect(needsAdapter(['C', 'F'])).toBe(false);
    expect(needsAdapter(['I'])).toBe(true);
  });

  it('beschreibt Steckdosen und Notruf knapp', () => {
    expect(plugLabel(facts({}))).toBe('Typen A, B · 100 V · 50/60 Hz');
    expect(plugLabel(facts({ plugs: ['G'], voltage: '230', frequency: '50' }))).toBe('Typ G · 230 V · 50 Hz');
    expect(emergencyLabel(facts({}))).toBe('Polizei 110 · Rettung und Feuerwehr 119');
    expect(emergencyLabel(facts({ general: '112', police: '112', ambulance: '112', fire: '112' }))).toBe('112');
    expect(emergencyLabel(facts({ general: '112', police: '110', ambulance: '112', fire: '112' })))
      .toBe('Notruf 112 · Polizei 110 · Rettung und Feuerwehr 112');
    expect(emergencyLabel(facts({ police: '17', ambulance: '15', fire: '18', general: '112' })))
      .toBe('Notruf 112 · Polizei 17 · Rettung 15 · Feuerwehr 18');
  });
});
