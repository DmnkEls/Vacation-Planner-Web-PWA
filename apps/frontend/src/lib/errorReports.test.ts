import { describe, expect, it } from 'vitest';
import { scrubPath } from './errorReports';

describe('Fehlerberichte', () => {
  it('ersetzt IDs und entfernt Abfragen', () => {
    expect(scrubPath('/api/v1/trips/3f1c2a9e-1234-4abc-9def-0123456789ab/routes?x=1')).toBe('/api/v1/trips/:id/routes');
    expect(scrubPath('/api/v1/notifications/42')).toBe('/api/v1/notifications/:n');
  });
});
