// Währung zu einem Land (ISO-3166-Alpha-2 aus der Ortssuche). Nur Länder, in die man üblicherweise reist; fehlt eines,
// bleibt die Währung, wie sie ist.

const EURO = ['AT', 'BE', 'CY', 'DE', 'EE', 'ES', 'FI', 'FR', 'GR', 'HR', 'IE', 'IT', 'LT', 'LU', 'LV', 'MT', 'NL', 'PT', 'SI', 'SK', 'AD', 'MC', 'SM', 'VA', 'ME', 'XK'];

const OTHER: Record<string, string> = {
  CH: 'CHF', LI: 'CHF', NO: 'NOK', SE: 'SEK', DK: 'DKK', IS: 'ISK', GB: 'GBP', IM: 'GBP', JE: 'GBP', GG: 'GBP',
  US: 'USD', PR: 'USD', CA: 'CAD', MX: 'MXN', CZ: 'CZK', PL: 'PLN', HU: 'HUF', RO: 'RON', BG: 'BGN', RS: 'RSD',
  AL: 'ALL', MK: 'MKD', BA: 'BAM', TR: 'TRY', EG: 'EGP', MA: 'MAD', TN: 'TND', ZA: 'ZAR', KE: 'KES', TZ: 'TZS',
  AE: 'AED', IL: 'ILS', JO: 'JOD', QA: 'QAR', JP: 'JPY', CN: 'CNY', HK: 'HKD', KR: 'KRW', TH: 'THB', VN: 'VND',
  ID: 'IDR', MY: 'MYR', SG: 'SGD', PH: 'PHP', IN: 'INR', LK: 'LKR', MV: 'MVR', AU: 'AUD', NZ: 'NZD', BR: 'BRL',
  AR: 'ARS', CL: 'CLP', PE: 'PEN', CO: 'COP', CR: 'CRC', DO: 'DOP', CU: 'CUP', GE: 'GEL', AM: 'AMD', UA: 'UAH',
};

const BY_COUNTRY: Record<string, string> = {
  ...Object.fromEntries(EURO.map((c) => [c, 'EUR'])),
  ...OTHER,
};

/** Währungscode (z. B. „EUR“) zum Länderkürzel (z. B. „pt“), oder `null`, wenn unbekannt. */
export function currencyForCountry(code: string | null | undefined): string | null {
  if (!code) return null;
  return BY_COUNTRY[code.trim().toUpperCase()] ?? null;
}
