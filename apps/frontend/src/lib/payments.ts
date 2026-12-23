import { api } from '../api/client';
import { costItemInput, markPaymentPaid } from './budget';
import { todayIso } from './format';
import { offerUndo } from './undoDelete';

/**
 * Speichert eine offene Zahlung als bezahlt und bietet „Rückgängig“ an. Die Position wird als Ganzes ersetzt, deshalb
 * wird sie vorher frisch geladen. Ist die Zahlung inzwischen bezahlt oder gelöscht, passiert nichts (false).
 */
export async function payWithUndo(tripId: string, paymentId: string, paidBy: string): Promise<boolean> {
  const { items } = await api.getBudget(tripId);
  const item = items.find((i) => i.payments.some((p) => p.id === paymentId));
  const input = item && markPaymentPaid(item, paymentId, todayIso(), paidBy);
  if (!item || !input) return false;
  await api.replaceCostItem(tripId, item.id, input);
  const rate = item.payments.length > 1 ? `, Rate ${item.payments.findIndex((p) => p.id === paymentId) + 1}` : '';
  offerUndo(`${item.title}${rate} als bezahlt markiert`, () => api.replaceCostItem(tripId, item.id, costItemInput(item)));
  return true;
}
