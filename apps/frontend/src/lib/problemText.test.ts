import { describe, expect, it } from 'vitest';
import { problemText } from './offline';

describe('Fehlertexte', () => {
  it('nimmt den Text des Servers, wenn er etwas sagt', () => {
    expect(problemText({ detail: 'Der Check-out muss nach dem Check-in liegen.' }, 422)).toBe('Der Check-out muss nach dem Check-in liegen.');
  });

  it('erklärt Gateway-Fehler statt nur die Nummer zu zeigen', () => {
    expect(problemText(null, 502)).toMatch(/nicht erreichbar.*Update/);
    expect(problemText({ title: 'Internal Server Error' }, 500)).toMatch(/schiefgegangen/);
    expect(problemText({ detail: 'NullPointerException at …' }, 500)).toMatch(/schiefgegangen/);
  });

  it('ersetzt allgemeine Titel und hat für Unbekanntes einen Satz', () => {
    expect(problemText({ title: 'Forbidden' }, 403)).toMatch(/Rechte/);
    expect(problemText(null, 418)).toMatch(/Code 418/);
  });
});
