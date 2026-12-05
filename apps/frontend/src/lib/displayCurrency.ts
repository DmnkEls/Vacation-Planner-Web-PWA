// Anzeigewährung (#110): Beträge in Reisewährung bekommen zusätzlich den Gegenwert in der Wunschwährung des Nutzers,
// z. B. „128.000 ¥ (≈ 800,00 €)“. Gerechnet wird mit dem Tageskurs der EZB; gespeichert und summiert wird weiter in
// der Reisewährung. Die Einstellung gilt pro Gerät.
import { ref, watch } from 'vue';
import { api, kv } from '../api/client';
import { formatMoney } from './format';

const KEY = 'vp:display-currency';
/** Leer = keine Umrechnung anzeigen. */
export const displayCurrency = ref<string>(readSetting());
const rates = ref(new Map<string, number>());
const asked = new Set<string>();

function readSetting(): string {
  try {
    const v = kv.getItem(KEY);
    return v === null ? 'EUR' : v;
  } catch {
    return 'EUR';
  }
}

watch(displayCurrency, (value) => {
  try { kv.setItem(KEY, value); } catch { /* Speicher voll – egal */ }
});

/** Kurs von `from` in die Anzeigewährung besorgen (einmal je Paar und Sitzung); ohne Netz bleibt es beim Betrag. */
export async function ensureRate(from: string | null | undefined): Promise<void> {
  const to = displayCurrency.value;
  if (!from || !to || from === to) return;
  const pair = `${from}>${to}`;
  if (asked.has(pair)) return;
  asked.add(pair);
  try {
    const r = await api.exchangeRate(from, to);
    rates.value = new Map(rates.value).set(pair, r.rate);
  } catch {
    asked.delete(pair); // später erneut versuchen
  }
}

/** Gegenwert in der Anzeigewährung oder null (gleiche Währung, keine Anzeige gewünscht, Kurs unbekannt). */
export function converted(amount: number, from: string): number | null {
  const to = displayCurrency.value;
  if (!to || from === to) return null;
  const rate = rates.value.get(`${from}>${to}`);
  return rate == null ? null : amount * rate;
}

/** „128.000 ¥ (≈ 800,00 €)“ – oder nur der Betrag, wenn es nichts umzurechnen gibt. */
export function moneyWithDisplay(amount: number, currency: string): string {
  const other = converted(amount, currency);
  const base = formatMoney(amount, currency);
  return other == null ? base : `${base} (≈ ${formatMoney(other, displayCurrency.value)})`;
}
