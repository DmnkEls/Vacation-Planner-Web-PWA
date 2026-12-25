// Formatierung und Eingabe-Parsing zentral (Beträge in Trip-Währung, Datum ohne UTC-Verschiebung).

export function formatMoney(amount: number, currency = 'EUR'): string {
  try {
    return new Intl.NumberFormat('de-DE', { style: 'currency', currency }).format(amount);
  } catch {
    return `${amount.toFixed(2)} ${currency}`;
  }
}

/** „12,50", „1.234,56" oder „12.5" → Zahl; ungültig oder ≤ 0 → null. */
export function parseAmount(text: string): number | null {
  const t = text.trim().replace(/\s/g, '').replace(/\.(?=\d{3}(\D|$))/g, '').replace(',', '.');
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return null;
  const n = Number(t);
  return n > 0 ? n : null;
}

/** ISO-Datum (YYYY-MM-DD) als lokales Datum; `new Date('2026-08-01')` wäre UTC und kann einen Tag verrutschen. */
export function parseIsoDate(iso: string): Date {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(y, m - 1, d);
}

/** Das heutige Datum in lokaler Zeitzone als ISO-Tag – Vorbelegung für Datumsfelder. */
export function todayIso(now = new Date()): string {
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

export function formatDate(iso?: string | null, withYear = false): string {
  if (!iso) return '';
  return parseIsoDate(iso).toLocaleDateString('de-DE', {
    day: 'numeric',
    month: 'short',
    ...(withYear ? { year: 'numeric' } : {}),
  });
}

/** Wie `formatDate`; das Jahr steht nur dabei, wenn der Tag fast ein Jahr oder weiter entfernt ist. */
export function formatNearDate(iso: string, today: string): string {
  const days = Math.abs(parseIsoDate(iso).getTime() - parseIsoDate(today).getTime()) / 86_400_000;
  return formatDate(iso, days > 330);
}

/** „Do, 25. Feb.“; das Jahr wie bei `formatNearDate`. */
export function formatDay(iso: string, today = todayIso()): string {
  return `${parseIsoDate(iso).toLocaleDateString('de-DE', { weekday: 'short' })}, ${formatNearDate(iso, today)}`;
}

/** „22. – 30. Mai 2027“ im selben Monat, sonst „25. Feb. – 11. März 2027“. */
export function formatRange(start?: string | null, end?: string | null): string {
  if (start && end && start === end) return formatDate(end, true);
  if (start && end && start.slice(0, 7) === end.slice(0, 7)) return `${parseIsoDate(start).getDate()}. – ${formatDate(end, true)}`;
  if (start && end) return `${formatDate(start)} – ${formatDate(end, true)}`;
  if (start) return `ab ${formatDate(start, true)}`;
  if (end) return `bis ${formatDate(end, true)}`;
  return 'Zeitraum offen';
}

/** „Island, Island“ → „Island“: Die Ortssuche hängt das Land an, auch wenn das Ziel selbst das Land ist. */
export function cleanPlace(destination?: string | null): string {
  return (destination ?? '').split(',').map((part) => part.trim()).filter((part, i, all) => part && part !== all[i - 1]).join(', ');
}

/** „Algarve, Portugal“ → „Algarve“ für schmale Zeilen. */
export function shortPlace(destination?: string | null): string {
  return destination?.split(',')[0].trim() ?? '';
}

/** Adresse und Ort als ein Text. Steht der Ort schon in der Adresse, kommt er nicht noch einmal dazu. */
export function joinPlace(address?: string | null, place?: string | null): string {
  const a = address?.trim() ?? '';
  const p = place?.trim() ?? '';
  if (!a || !p) return a || p;
  const town = shortPlace(p);
  const known = a.split(',').some((part) => part.trim() === town || part.trim().endsWith(` ${town}`));
  return known ? a : `${a}, ${p}`;
}

/** Tage bis zum Datum (heute = 0); null ohne Datum. */
export function daysUntil(iso?: string | null): number | null {
  if (!iso) return null;
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return Math.round((parseIsoDate(iso).getTime() - today.getTime()) / 86_400_000);
}

export function countdownLabel(start?: string | null, end?: string | null): string | null {
  const d = daysUntil(start);
  if (d === null) return null;
  if (d > 1) return `in ${d} Tagen`;
  if (d === 1) return 'morgen';
  if (d === 0) return 'heute';
  const e = daysUntil(end);
  return e !== null && e >= 0 ? 'läuft gerade' : null;
}
