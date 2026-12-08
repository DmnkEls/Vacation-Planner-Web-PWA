/**
 * Kurs für ein Eingabefeld: höchstens fünf gültige Stellen, deutsches Komma, nie in Exponentenschreibweise.
 * 0.00625 → „0,00625“, 152.3809524 → „152,38“, 1 → „1“.
 */
export function formatRate(rate: number): string {
  if (!Number.isFinite(rate) || rate <= 0) return '';
  // Höchstens sechs Nachkommastellen: so viele nehmen Eingabe und Datenbank (NUMERIC(12, 6)) an.
  const rounded = Math.max(Number(rate.toPrecision(5)), 0.000001);
  return rounded.toFixed(6).replace(/0+$/, '').replace(/\.$/, '').replace('.', ',');
}

/** ISO-Datum „2026-12-04“ → „4.12.2026“ für den Hinweis „Tageskurs vom …“. */
export function formatRateDate(iso: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso);
  return m ? `${Number(m[3])}.${Number(m[2])}.${m[1]}` : iso;
}
