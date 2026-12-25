import { describe, expect, it } from 'vitest';
import { openingHoursLines, openingHoursText } from './openingHours';

/** Zum Lesen: geschützte Leerzeichen wie normale. */
const text = (raw: string) => openingHoursText(raw).replaceAll('\u00A0', ' ');

describe('Öffnungszeiten auf Deutsch', () => {
  it.each([
    // Tage
    ['Mo-Su 09:00-17:00', 'täglich 9–17 Uhr'],
    ['Mo-Su,PH 09:00-17:00', 'täglich 9–17 Uhr'],
    ['09:30-22:00; Tu off', 'täglich 9:30–22 Uhr · Di geschlossen'],
    ['Tu-Su 10:00-18:00', 'Di–So 10–18 Uhr'],
    ['Sa-Su 10:00-18:00', 'Sa, So 10–18 Uhr'],
    ['Mo,We,Fr 08:00-12:00', 'Mo, Mi, Fr 8–12 Uhr'],
    ['Th-Mo 12:00-22:00', 'Do–Mo 12–22 Uhr'],
    ['Mo-Tu,Th-Su 13:00-22:00; We off', 'Do–Di 13–22 Uhr · Mi geschlossen'],
    ['PH off', 'feiertags geschlossen'],
    ['Fr,We[2] 10:00-20:00; Su[-1] off', 'Fr und 2. Mi im Monat 10–20 Uhr · letzter So im Monat geschlossen'],
    ['Tu-Su', 'Di–So geöffnet'],
    // gleiche Zeiten rücken zusammen
    ['Mo-Fr 10:00-20:00; Sa-Su 09:00-21:00; PH 09:00-21:00', 'Mo–Fr 10–20 Uhr · Sa, So und feiertags 9–21 Uhr'],
    ['Tu-Th 10:00-18:00, Fr 10:00-20:00, Sa-Su 10:00-18:00', 'Di–Do, Sa, So 10–18 Uhr · Fr 10–20 Uhr'],
    ['Mo-Fr 09:00-16:00; Sa-Su off; PH off', 'Mo–Fr 9–16 Uhr · Sa, So und feiertags geschlossen'],
    // ein Tag kommt zweimal vor: Reihenfolge der Quelle bleibt
    ['Mo-Su 07:00-22:00; Sa 07:00-19:00', 'täglich 7–22 Uhr · Sa 7–19 Uhr'],
    ['Mo-Sa 12:00-14:00; 19:00-22:00', 'Mo–Sa 12–14 Uhr · 19–22 Uhr'],
    // Uhrzeiten
    ['Mo-Sa 12:00-14:30, 19:00-22:30', 'Mo–Sa 12–14:30 und 19–22:30 Uhr'],
    ['Mo-Fr 08:00-10:00,12:00-14:00,18:00-22:00', 'Mo–Fr 8–10, 12–14 und 18–22 Uhr'],
    ['Mo-Th 11:00-00:00; Fr-Sa 11:00-02:00; Su 11:00-26:00', 'Mo–Do 11–24 Uhr · Fr–So 11–2 Uhr'],
    ['17:00+', 'täglich ab 17 Uhr'],
    ['Mo-Su 10:30-20:00+', 'täglich 10:30–20 Uhr oder länger'],
    ['24/7', 'rund um die Uhr geöffnet'],
    ['Mo-Fr 00:00-24:00', 'Mo–Fr rund um die Uhr'],
    ['off', 'geschlossen'],
    // Zeiträume
    ['Mar-Oct Mo-Su 05:50-17:30; Nov-Feb Mo-Su 06:20-16:30', 'März–Okt. 5:50–17:30 Uhr · Nov.–Feb. 6:20–16:30 Uhr'],
    ['Oct-May: Tu-Fr 10:00-19:00', 'Okt.–Mai: Di–Fr 10–19 Uhr'],
    ['09:00-20:00; Oct 01-Mar 31: 09:00-17:00', 'täglich 9–20 Uhr · 1. Okt.–31. März 9–17 Uhr'],
    ['Tu-Su 10:00-17:00; Jan 01,May 01,Dec 24-26 off', 'Di–So 10–17 Uhr · 1. Jan., 1. Mai, 24.–26. Dez. geschlossen'],
    ['Tu-Su 10:00-18:00; Jan 01 off; easter off; easter +1 day off', 'Di–So 10–18 Uhr · 1. Jan., Ostersonntag, Ostermontag geschlossen'],
    ['2027 Nov 27-2027 Dec 24 Mo-Su 11:30-22:30', '27. Nov. 2027–24. Dez. 2027 11:30–22:30 Uhr'],
    ['week 1-14 Mo-Th 10:00-15:00', 'KW 1–14: Mo–Do 10–15 Uhr'],
    // andere Schreibweisen
    ['Di-So 10:00-18:00', 'Di–So 10–18 Uhr'],
    ['Tu–Fr 17h-22h30; Mo closed', 'Di–Fr 17–22:30 Uhr · Mo geschlossen'],
    ['Mo-Su 12:30- 15:00', 'täglich 12:30–15 Uhr'],
    // Zusätze
    ['Mo-Fr 10:00-12:00 "by appointment"', 'Mo–Fr 10–12 Uhr · nach Vereinbarung'],
    ['Mo-Su 10:00-20:00 "Last admission 30 minutes before closing"', 'täglich 10–20 Uhr · letzter Einlass 30 Min. vor Schluss'],
    ['Tu-Sa 13:00-19:30; "also open during events"', 'Di–Sa 13–19:30 Uhr · „also open during events“'],
    // nicht verstanden: bleibt stehen, nur Tage und Monate auf Deutsch
    ['Tu sunrise-sunset', 'Di sunrise-sunset'],
    ['SH Mo-Fr 10:00-16:00', 'in den Schulferien Mo-Fr 10:00-16:00'],
    ['', ''],
  ])('%s → %s', (raw, german) => {
    expect(text(raw)).toBe(german);
  });

  it('nennt gleiche Zusätze nur einmal', () => {
    expect(text('Mo-Fr 10:00-20:00 "Admission ends one hour prior to closing time"; PH 09:00-21:00 "Admission ends one hour prior to closing time"'))
      .toBe('Mo–Fr 10–20 Uhr · feiertags 9–21 Uhr · letzter Einlass 1 Std. vor Schluss');
  });

  it('gibt jeder Angabe eine Zeile, ab fünf Angaben geht es fortlaufend weiter', () => {
    expect(openingHoursLines('Tu-Su 10:00-18:00; Mo off')).toBe('Di–So 10–18\u00A0Uhr\nMo geschlossen');
    expect(openingHoursLines('Mo 08:00-09:00; Tu 08:00-10:00; We 08:00-11:00; Th 08:00-12:00; Fr 08:00-13:00')).not.toContain('\n');
  });
});
