/**
 * Öffnungszeiten aus OpenStreetMap lesbar machen: aus „Tu-Su 10:00-18:00; PH off“ wird „Di–So 10–18 Uhr · feiertags
 * geschlossen“. Nur die Schreibweise ändert sich, die Angaben bleiben; gleiche Zeiten rücken zusammen. Einen Teil, den
 * die App nicht versteht, zeigt sie unverändert, nur mit deutschen Tagen und Monaten.
 */
const DAYS = ['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su'];
const GERMAN_DAYS = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So'];
const MONTHS: Record<string, string> = {
  Jan: 'Jan.', Feb: 'Feb.', Mar: 'März', Apr: 'Apr.', May: 'Mai', Jun: 'Juni',
  Jul: 'Juli', Aug: 'Aug.', Sep: 'Sept.', Oct: 'Okt.', Nov: 'Nov.', Dec: 'Dez.',
};
/** Feste Tage rund um Ostern, gezählt ab Ostersonntag. */
const EASTER: Record<string, string> = {
  '-2': 'Karfreitag', '0': 'Ostersonntag', '1': 'Ostermontag', '39': 'Christi Himmelfahrt', '49': 'Pfingstsonntag', '50': 'Pfingstmontag',
};
const WORDS: Record<string, string> = {
  ...MONTHS, ...Object.fromEntries(DAYS.map((d, i) => [d, GERMAN_DAYS[i]])),
  PH: 'feiertags', SH: 'in den Schulferien', off: 'geschlossen', closed: 'geschlossen', open: 'geöffnet',
};

// Eine Regel: [Zeitraum] [Tage] [Uhrzeiten] [off] – nach dem Aufräumen ohne Leerzeichen um „-“ und „,“
const list = (item: string) => `${item}(?:,${item})*`;
const DATE = `(?:(?:\\d{4} )?(?:${Object.keys(MONTHS).join('|')})(?: \\d{1,2}(?!\\d|:\\d))?|easter(?: ?[+-]\\d+ days?)?)`;
const PERIOD = `(?:week \\d{1,2}(?:-\\d{1,2})?|${DATE}(?:-(?:${DATE}|\\d{1,2}(?!\\d|:\\d)))?)`;
const DAY = `(?:${DAYS.join('|')}|PH|SH)`;
const TIME = '\\d{1,2}:\\d{2}';
const RULE = new RegExp(
  `^(${list(PERIOD)})?:? ?(${list(`${DAY}(?:-${DAY}|\\[(?:-1|[1-5])\\])?`)})?:? ?(${list(`${TIME}(?:-${TIME}\\+?|\\+)`)})?(?: ?(off|closed|open))?$`,
);

interface Rule { period: string; week: Set<number>; extra: string[]; times: string; closed: boolean }

/** Für Notizen: alle Angaben in einer Zeile, mit „ · “ getrennt. */
export function openingHoursText(raw: string): string {
  return openingHoursParts(raw).join(' · ');
}

/** Für die Listen: eine Zeile je Angabe. Ab fünf Angaben fortlaufend, sonst würde die Karte zu lang. */
export function openingHoursLines(raw: string): string {
  const parts = openingHoursParts(raw);
  return parts.join(parts.length > 4 ? ' · ' : '\n');
}

export function openingHoursParts(raw: string): string[] {
  const notes: string[] = [];
  const text = raw
    .replace(/"([^"]*)"/g, (_, note: string) => { if (note.trim()) notes.push(noteText(note.trim())); return ' '; })
    .replace(/[–—]/g, '-')
    .replace(/\s+/g, ' ')
    .replace(/\bDi\b/g, 'Tu').replace(/\bMi\b/g, 'We').replace(/\bDo\b/g, 'Th').replace(/\bSo\b/g, 'Su') // deutsch eingetragen
    .replace(/\b(\d{1,2})h(\d{2})?\b/g, (_, h: string, m?: string) => `${h}:${m ?? '00'}`)
    .replace(/ ?, ?/g, ',')
    .replace(/(\d|[a-zH]) ?- ?(?=\d{1,2}:|[A-Z])/g, '$1-')
    .replace(/(:\d\d\+?|off|closed),(?=[A-Za-z])/g, '$1;'); // „…-19:00, Sa 10:00-18:00“ ist eine weitere Regel
  if (text.trim() === '24/7') return ['rund um die Uhr geöffnet', ...notes];
  const parts = text.split(/;|\|\|/).map((p) => p.trim()).filter(Boolean);
  const rules = parts.map(parseRule);
  return [...new Set([...merge(rules).map((r, i) => (typeof r === 'string' ? r : ruleText(r, i === 0))), ...notes])];
}

function parseRule(part: string): Rule | string {
  const [, period, days, times, state] = RULE.exec(part) ?? [];
  if (!period && !days && !times && !state) return part.replace(/[A-Za-z]+/g, (word) => WORDS[word] ?? word);
  const rule: Rule = { period: period ? periodText(period) : '', week: new Set(), extra: [], times: times ? timesText(times) : '', closed: state === 'off' || state === 'closed' };
  for (const item of days?.split(',') ?? []) {
    const nth = /\[(.+)\]/.exec(item)?.[1];
    const [from, to = from] = item.replace(/\[.+/, '').split('-').map((d) => DAYS.indexOf(d));
    if (nth) rule.extra.push(`${nth === '-1' ? 'letzter' : `${nth}.`} ${GERMAN_DAYS[from]} im Monat`);
    else if (from < 0 || to < 0) rule.extra.push(WORDS[item] ?? item);
    else for (let d = from; ; d = (d + 1) % 7) { rule.week.add(d); if (d === to) break; } // „Th-Mo“ geht über das Wochenende
  }
  return rule;
}

/**
 * Gleiche Zeiten zusammenfassen: „Mo-Fr 9–18; Sa 10–14; PH 10–14“ → „Mo–Fr …“, „Sa und feiertags …“. Kommt ein Tag
 * zweimal vor, hebt die spätere Regel die frühere auf oder ergänzt sie; dann bleibt alles in der Reihenfolge der Quelle.
 */
function merge(rules: (Rule | string)[]): (Rule | string)[] {
  const names = rules.flatMap((r) => (typeof r === 'string' ? [] : [...r.week, ...r.extra].map((d) => `${r.period}|${d}`)));
  if (new Set(names).size < names.length) return rules;
  const out: (Rule | string)[] = [];
  for (const rule of rules) {
    const same = typeof rule === 'string' ? undefined : out.find((o): o is Rule => typeof o !== 'string'
      && o.closed === rule.closed && o.times === rule.times
      && (hasDays(o) && hasDays(rule) ? o.period === rule.period : !hasDays(o) && !hasDays(rule) && !!o.period && !!rule.period));
    if (!same || typeof rule === 'string') { out.push(typeof rule === 'string' ? rule : { ...rule, week: new Set(rule.week), extra: [...rule.extra] }); continue; }
    if (hasDays(rule)) { rule.week.forEach((d) => same.week.add(d)); same.extra.push(...rule.extra); }
    else same.period += `, ${rule.period}`;
  }
  return out;
}
const hasDays = (r: Rule) => r.week.size > 0 || r.extra.length > 0;

function ruleText(rule: Rule, first: boolean): string {
  // Ohne Tage gilt die Zeit jeden Tag; „täglich“ steht nur dort, wo es sonst unklar wäre
  const daily = rule.week.size === 7 || (!hasDays(rule) && first && !!rule.times);
  const days = daily ? (rule.period ? '' : 'täglich') : daysText(rule);
  return [
    rule.period && days ? `${rule.period}:` : rule.period, days, rule.times,
    rule.closed ? 'geschlossen' : rule.times ? '' : 'geöffnet',
  ].filter(Boolean).join(' ');
}

/** „Mo–Fr“, „Sa, So und feiertags“, „Do–Mo“ – ab drei Tagen am Stück ein Bereich. */
function daysText({ week, extra }: Rule): string {
  const runs: number[][] = [];
  for (let d = 0; d < 7; d++) {
    if (!week.has(d)) continue;
    if (week.has(d - 1)) runs[runs.length - 1].push(d);
    else runs.push([d]);
  }
  const last = runs[runs.length - 1];
  if (runs.length > 1 && week.has(0) && week.has(6) && runs[0].length + last.length > 2) {
    runs.pop();
    runs[0] = [...last, ...runs[0]];
  }
  const days = runs.flatMap((r) => (r.length > 2 ? `${GERMAN_DAYS[r[0]]}–${GERMAN_DAYS[r[r.length - 1]]}` : r.map((d) => GERMAN_DAYS[d])));
  return [days.join(', '), ...extra].filter(Boolean).join(' und ');
}

function timesText(times: string): string {
  if (/^0?0:00-(?:24|0?0):00$/.test(times)) return 'rund um die Uhr';
  const spans = times.split(',').map((span) => {
    const [from, to] = span.replace('+', '').split('-');
    return to ? `${hour(from)}–${hour(to, true)}` : `ab ${hour(from)}`;
  });
  const last = spans.pop()!;
  return `${spans.length ? `${spans.join(', ')} und ` : ''}${last}\u00A0Uhr${/-.*\+$/.test(times.split(',').pop()!) ? ' oder länger' : ''}`;
}

/** „10:00“ → „10“, „18:30“ → „18:30“, „26:00“ → „2“; Mitternacht als Ende ist „24“. */
function hour(time: string, end = false): string {
  const [h, m] = time.split(':').map(Number);
  const value = h > 24 || (h === 24 && m > 0) ? h - 24 : end && h === 0 && m === 0 ? 24 : h;
  return m ? `${value}:${String(m).padStart(2, '0')}` : String(value);
}

/** „Mar 15-Oct 31“ → „15. März–31. Okt.“, „Dec 24-26“ → „24.–26. Dez.“, „easter +1 day“ → „Ostermontag“. */
function periodText(period: string): string {
  return period
    .replace(/week (\d+)(?:-(\d+))?/g, (_, from: string, to?: string) => `KW ${from}${to ? `–${to}` : ''}`)
    .replace(/easter(?: ?([+-]\d+) days?)?/g, (all, days?: string) => EASTER[String(Number(days ?? 0))] ?? all.replace('easter', 'Ostern').replace(/days?/, 'Tage'))
    .replace(/(?:(\d{4}) )?([A-Z][a-z]{2})(?: (\d{1,2})(?:-(\d{1,2})(?!\d))?)?(?=[-,]|$)/g, (all, year: string | undefined, month: string, from?: string, to?: string) =>
      (MONTHS[month] ? `${from ? `${Number(from)}.${to ? `–${Number(to)}.` : ''} ` : ''}${MONTHS[month]}${year ? ` ${year}` : ''}` : all))
    .replace(/-/g, '–').replace(/,/g, ', ');
}

/** Häufige Zusätze auf Deutsch, alles andere im Original. */
function noteText(note: string): string {
  if (/by appointment|appointment only|nach (?:absprache|vereinbarung)|rendez-vous|cita previa|su appuntamento/i.test(note)) return 'nach Vereinbarung';
  const entry = /(?:admission|entry|entrance)\D*?\b(one|\d+) ?(h|hours?|min|minutes?)\b.*?\b(?:before|prior)\b/i.exec(note);
  if (entry) return `letzter Einlass ${entry[1].toLowerCase() === 'one' ? 1 : entry[1]} ${entry[2].startsWith('h') ? 'Std.' : 'Min.'} vor Schluss`;
  return `„${note}“`;
}
