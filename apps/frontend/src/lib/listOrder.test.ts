import { describe, expect, it } from 'vitest';
import { sortExpenses, sortParticipants, sortTemplates } from './listOrder';
import type { ExpenseDto, ParticipantDto, PackingTemplateDto } from '../api/client';

const ex = (id: string, date: string | null, description: string | null = null): ExpenseDto =>
  ({ id, payerId: 'p', amount: 1, date, description, participants: [] });

describe('sortExpenses', () => {
  it('ordnet nach Datum, ohne Datum ans Ende', () => {
    const out = sortExpenses([ex('c', null), ex('b', '2026-12-16'), ex('a', '2026-12-15')]);
    expect(out.map((e) => e.id)).toEqual(['a', 'b', 'c']);
  });

  it('nimmt bei gleichem Datum die Beschreibung als Folge', () => {
    const out = sortExpenses([ex('z', '2026-12-15', 'Taxi'), ex('y', '2026-12-15', 'Bahn')]);
    expect(out.map((e) => e.id)).toEqual(['y', 'z']);
  });

  it('verändert die Eingabe nicht', () => {
    const input = [ex('b', '2026-12-16'), ex('a', '2026-12-15')];
    sortExpenses(input);
    expect(input[0].id).toBe('b');
  });
});

describe('sortParticipants', () => {
  it('setzt den Organisator zuerst und sortiert dann nach Rolle und Name', () => {
    const p = (userId: string, role: ParticipantDto['role'], displayName: string): ParticipantDto =>
      ({ tripId: 't', userId, role, displayName });
    const out = sortParticipants([p('1', 'VIEWER', 'Zoe'), p('2', 'OWNER', 'Anna'), p('3', 'EDITOR', 'Ben')]);
    expect(out.map((x) => x.displayName)).toEqual(['Anna', 'Ben', 'Zoe']);
  });
});

describe('sortTemplates', () => {
  it('sortiert Vorlagen alphabetisch', () => {
    const t = (id: string, name: string): PackingTemplateDto => ({ id, name, items: [] });
    expect(sortTemplates([t('1', 'Strand'), t('2', 'Camping'), t('3', 'Handgepäck')]).map((x) => x.name))
      .toEqual(['Camping', 'Handgepäck', 'Strand']);
  });
});
