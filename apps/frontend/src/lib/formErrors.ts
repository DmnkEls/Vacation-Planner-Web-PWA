// Fehler in Formularen: Jeder gehört zu einem Feld. Er steht an diesem Feld, und über dem Absende-Knopf steht, welche
// Angaben noch fehlen. Der Teil für die Oberfläche steht in useFormErrors.ts.

export interface FieldError {
  /** Name des Felds (FormField `name`); leer, wenn der Fehler zu keinem Feld gehört. */
  field: string;
  message: string;
  /** Pflichtangabe fehlt noch (statt: Angabe stimmt nicht) */
  missing?: boolean;
}

/** Verstoß gegen eine Fachregel, der das betroffene Feld nennt. */
export class FieldProblem extends Error {
  readonly field: string;
  constructor(field: string, message: string) {
    super(message);
    this.field = field;
  }
}

/** Führt eine Prüfung aus, die beim ersten Verstoß wirft, und gibt ihn als Feldfehler zurück. */
export function caught(check: () => unknown): FieldError[] {
  try {
    check();
    return [];
  } catch (e) {
    return [{ field: e instanceof FieldProblem ? e.field : '', message: (e as Error).message }];
  }
}

const MAX_NAMED = 3;
const COUNT = ['', 'Eine Angabe fehlt', 'Zwei Angaben fehlen', 'Drei Angaben fehlen'];
const list = new Intl.ListFormat('de', { type: 'conjunction' });

/** Zeile über dem Knopf: „Eine Angabe fehlt noch: Von“, „Bitte prüfen: Kurs“; ohne bekanntes Feld die Meldung selbst. */
export function errorSummary(errors: readonly FieldError[], labelOf: (field: string) => string | undefined): string | null {
  if (!errors.length) return null;
  const labels = errors.map((e) => labelOf(e.field));
  if (labels.includes(undefined)) return errors[labels.indexOf(undefined)].message;
  const named = labels as string[];
  const text = named.length > MAX_NAMED ? `${named.slice(0, MAX_NAMED).join(', ')}\u00a0…` : list.format(named);
  if (!errors.every((e) => e.missing)) return `Bitte prüfen: ${text}`;
  return `${COUNT[named.length] ?? `${named.length} Angaben fehlen`} noch: ${text}`;
}
