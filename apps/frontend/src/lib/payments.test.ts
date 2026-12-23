// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { budget, costItem } from '../test/fixtures';
import { todayIso } from './format';
import { payWithUndo } from './payments';
import { resetUndoDelete, undoPendingDelete, undoToast } from './undoDelete';

const item = costItem({ payments: [
  { id: 'p1', date: '2027-01-12', amount: 100, paidOn: null, paidBy: null },
  { id: 'p2', date: '2027-02-12', amount: 200, paidOn: null, paidBy: null },
] });
const replace = vi.spyOn(api, 'replaceCostItem');

beforeEach(() => {
  vi.spyOn(api, 'getBudget').mockResolvedValue(budget(item));
  replace.mockReset().mockResolvedValue(item as never);
});
afterEach(() => { resetUndoDelete(); });

describe('Als bezahlt markieren', () => {
  it('speichert genau diese Zahlung und stellt sie mit „Rückgängig“ wieder her', async () => {
    expect(await payWithUndo('t1', 'p2', 'u-anna')).toBe(true);
    expect(replace.mock.calls[0][2].payments).toMatchObject([{ id: 'p1', paidOn: null }, { id: 'p2', paidOn: todayIso(), paidBy: 'u-anna' }]);
    expect(undoToast.value?.label).toBe('Surfkurs, Rate 2 als bezahlt markiert');
    undoPendingDelete();
    await vi.waitFor(() => expect(replace).toHaveBeenCalledTimes(2));
    expect(replace.mock.calls[1][2].payments).toMatchObject([{ id: 'p1', paidOn: null }, { id: 'p2', paidOn: null }]);
  });

  it('tut nichts, wenn die Zahlung inzwischen weg oder bezahlt ist', async () => {
    expect(await payWithUndo('t1', 'weg', 'u-anna')).toBe(false);
    vi.mocked(api.getBudget).mockResolvedValue(budget(costItem({ payments: [{ id: 'p1', date: '2027-01-12', amount: 100, paidOn: '2027-01-02', paidBy: 'u-ben' }] })));
    expect(await payWithUndo('t1', 'p1', 'u-anna')).toBe(false);
    expect(replace).not.toHaveBeenCalled();
    expect(undoToast.value).toBeNull();
  });
});
