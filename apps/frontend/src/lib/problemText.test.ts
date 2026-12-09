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

describe('problemText bei 503', () => {
  it('nimmt den Text des Servers, wenn ein externer Dienst fehlt', () => {
    expect(problemText({ detail: 'OpenStreetMap antwortet gerade nicht.' }, 503)).toBe('OpenStreetMap antwortet gerade nicht.');
  });
  it('bleibt beim allgemeinen Text ohne eigenen Text', () => {
    expect(problemText({ detail: 'Service Unavailable' }, 503)).toContain('startet er nach einem Update neu');
    expect(problemText(null, 503)).toContain('startet er nach einem Update neu');
  });

  it('zeigt bei 404 nie die interne ID aus der Server-Meldung', () => {
    const text = problemText({ title: 'Nicht gefunden', detail: 'Trip nicht gefunden: 3f2a9c1e-7b4d-4e8a-9f10-2c5d6e7f8a9b' }, 404);
    expect(text).not.toMatch(/3f2a9c1e|Trip nicht gefunden/);
    expect(text).toMatch(/Nicht gefunden/);
  });
});
