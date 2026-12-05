import { describe, expect, it } from 'vitest';
import { helpTexts } from './helpTexts';

describe('helpTexts', () => {
  it('führt jeden Begriff mit ein bis drei vollständigen Sätzen', () => {
    for (const [key, entry] of Object.entries(helpTexts)) {
      expect(entry.term.trim(), key).not.toBe('');
      const sentences = entry.text.match(/[.!?](?=\s|$)/g) ?? [];
      expect(sentences.length, key).toBeGreaterThanOrEqual(1);
      expect(sentences.length, key).toBeLessThanOrEqual(3);
      expect(entry.text, key).toMatch(/^[A-ZÄÖÜ„“]/);
      expect(entry.text, key).toMatch(/[.!?]$/);
      expect(entry.text.length, key).toBeLessThanOrEqual(320);
    }
  });

  it('kennt die Begriffe der Issue-Liste in fester Reihenfolge', () => {
    expect(Object.keys(helpTexts)).toEqual([
      'costsTotal', 'costsPaid', 'costsOpen', 'costsSplit', 'costsItems', 'costsMarkPaid', 'costsEstimated',
      'costsBooked', 'costsBookedBy', 'costsRate', 'costsPayments', 'costsPaymentPaid', 'costsBalance',
      'costsSettlement', 'costsExpenses',
      'upcomingPayments', 'savingsTarget', 'savingsMonthly',
      'accommodationStatus', 'accommodationPriceUnit', 'accommodationRate', 'restaurants', 'sights', 'weather',
      'deadlines', 'deadlineReminder', 'deadlineDone', 'deadlineMissed',
      'inviteLink', 'roles',
      'offlinePending', 'offlineFailed',
      'costsSplitMode', 'costsSplitPersons', 'pushNotifications', 'costsDifference',
      'leaveQuota', 'leaveProposal', 'leaveBlocked',
      'packingTemplates', 'packingTemplateDefault',
    ]);
  });
});
