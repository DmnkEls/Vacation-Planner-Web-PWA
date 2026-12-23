import { computed, nextTick, reactive, ref, type InjectionKey } from 'vue';
import { errorSummary, type FieldError } from './formErrors';

/**
 * Prüft ein Formular beim Absenden. `check` nennt alle Fehler des aktuellen Stands. Gezeigt werden nur die beim Absenden
 * gefundenen; ist einer behoben, verschwindet er sofort. Beim Tippen kommen keine neuen dazu. Die Bausteine dazu sind
 * FormBody, FormField und MoreFields.
 */
export function useFormErrors(prefix: string, check: () => FieldError[]) {
  const found = ref<FieldError[]>([]);
  /** Beschriftungen der Felder; jedes FormField trägt seine ein. */
  const labels = reactive(new Map<string, string>());
  /** Aufklappbare Bereiche: öffnen sich, wenn das Feld mit dem Fehler in ihnen liegt. */
  const panels = new Set<(field: HTMLElement) => void>();

  const open = computed(() => {
    if (!found.value.length) return [];
    const now = check();
    return found.value.flatMap((e) => now.find((n) => n.field === e.field) ?? []);
  });
  const summary = computed(() => errorSummary(open.value, (field) => labels.get(field)));
  const messageOf = (field: string) => open.value.find((e) => e.field === field)?.message ?? null;

  /** Wahr, wenn alles stimmt; sonst springt der Fokus zum ersten Feld mit Fehler. */
  async function validate(): Promise<boolean> {
    found.value = check();
    const first = found.value[0];
    if (!first) return true;
    const field = first.field ? document.getElementById(`${prefix}-${first.field}`) : null;
    if (field) {
      for (const reveal of panels) reveal(field);
      await nextTick();
      field.focus();
    }
    return false;
  }

  /** Für ein frisch geöffnetes Formular. */
  function reset() {
    found.value = [];
  }

  return { prefix, labels, panels, summary, messageOf, validate, reset };
}

export type FormErrors = ReturnType<typeof useFormErrors>;
export const FORM_ERRORS: InjectionKey<FormErrors> = Symbol('formErrors');
