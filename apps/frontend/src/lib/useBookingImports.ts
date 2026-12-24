import { computed, onMounted, onUnmounted, ref, type UnwrapNestedRefs } from 'vue';
import { api, cachedGet, uploadBooking, type BookingImportDto, type BookingReviewDto } from '../api/client';
import { fileProblem } from './bookingImports';
import { useAction } from './useAction';

/** Was der Dateidialog anbietet. */
export const BOOKING_ACCEPT = 'application/pdf,image/*,text/plain,text/html,.eml,.pdf';

/**
 * Buchungen einer Reise (#114, #155): hochladen, den Stand des Lesens verfolgen und Eingetragenes bestätigen. Die App
 * erkennt die Art selbst – eine PDF mit Flug und Hotel landet in Strecken und Unterkunft, egal wo sie hochgeladen wurde.
 */
export function useBookingImports(o: {
  tripId: string;
  /** Darf hochladen – sonst werden nur die Einträge zum Bestätigen geladen. */
  upload: () => boolean;
  onImported: () => void;
}) {
  /** Eingetragenes, das noch bestätigt werden soll. */
  const reviews = ref<BookingReviewDto[]>([]);
  const act = useAction();
  const send = useAction();
  const problem = ref<string | null>(null);
  /** Importe dieser Reise, die gerade gelesen werden oder gerade fertig wurden (nur in dieser Ansicht). */
  const watched = ref<BookingImportDto[]>([]);
  /** Der erste Abruf ist fertig (oder gescheitert). */
  const loaded = ref(false);
  let timer: ReturnType<typeof setInterval> | undefined;

  const isReading = (s: string | undefined) => s === 'QUEUED' || s === 'IN_PROGRESS';
  const reading = computed(() => watched.value.filter((i) => isReading(i.status)));
  const failed = computed(() => watched.value.filter((i) => i.status === 'FAILED'));
  const checking = computed(() => watched.value.filter((i) => i.status === 'NEEDS_REVIEW'));

  async function loadReviews() {
    reviews.value = await api.bookingReviews(o.tripId).catch(() => []);
  }

  const unfinished = (i: BookingImportDto) => i.tripId === o.tripId && (isReading(i.status) || i.status === 'NEEDS_REVIEW');

  /** Zeigt den letzten bekannten Stand, solange der erste Abruf läuft; falsch, wenn es keinen gibt. */
  function showCached(): boolean {
    const known = cachedGet<BookingReviewDto[]>(`/api/v1/trips/${o.tripId}/booking-reviews`);
    const list = o.upload() ? cachedGet<BookingImportDto[]>('/api/v1/booking-imports') : [];
    if (!known || !list) return false;
    reviews.value = known;
    watched.value = list.filter(unfinished);
    return true;
  }

  async function refresh() {
    let list: BookingImportDto[];
    try {
      list = await api.bookingImports();
    } catch {
      return; // nächster Versuch beim nächsten Takt
    }
    // Der erste Abruf vergleicht nicht mit dem gemerkten Stand: Was seitdem fertig wurde, ist schon eingetragen
    const before = new Map(loaded.value ? watched.value.map((i) => [i.id, i.status]) : []);
    // Laufende Importe dieser Reise (auch von früher), dazu alles, was diese Ansicht beobachtet
    const mine = list.filter((i) => before.has(i.id) || unfinished(i));
    const finished = mine.filter((i) => isReading(before.get(i.id)) && i.status === 'DONE');
    watched.value = mine.filter((i) => i.status !== 'DONE');
    if (finished.length) {
      await loadReviews();
      o.onImported();
    }
    syncTimer();
  }

  function syncTimer() {
    if (reading.value.length && !timer) timer = setInterval(() => void refresh(), 8_000);
    if (!reading.value.length && timer) {
      clearInterval(timer);
      timer = undefined;
    }
  }

  async function upload(input: { file?: File; text?: string }): Promise<boolean> {
    problem.value = null;
    const created = await send.run(() => uploadBooking({
      file: input.file, fileName: input.file?.name, text: input.text, tripId: o.tripId,
    }));
    if (!created) return false;
    watched.value = [...watched.value.filter((i) => i.id !== created.id), { ...created, status: 'QUEUED' }];
    syncTimer();
    return true;
  }

  /** Lädt die gewählte Datei eines Dateifelds hoch; wahr, wenn sie angenommen wurde. */
  async function uploadPicked(e: Event): Promise<boolean> {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = ''; // dieselbe Datei später noch einmal wählbar
    if (!file) return false;
    problem.value = fileProblem(file);
    return problem.value ? false : upload({ file });
  }

  async function uploadText(text: string): Promise<boolean> {
    if (text.trim()) return upload({ text: text.trim() });
    problem.value = 'Füge den Text der Bestätigung ein.';
    return false;
  }

  const dismiss = (id: string) => { watched.value = watched.value.filter((i) => i.id !== id); };

  const confirm = (r: BookingReviewDto) => act.run(async () => {
    await api.confirmBookingReview(o.tripId, r.kind, r.itemId);
    reviews.value = reviews.value.filter((x) => x.itemId !== r.itemId);
  });

  onMounted(async () => {
    await Promise.all([loadReviews(), o.upload() ? refresh() : null]);
    loaded.value = true;
  });
  onUnmounted(() => clearInterval(timer));

  return { loaded, reviews, reading, failed, checking, problem, sending: send.pending, sendError: send.error,
    confirming: act.pending, confirmError: act.error, showCached, refresh, uploadPicked, uploadText, dismiss, confirm };
}

export type BookingImports = UnwrapNestedRefs<ReturnType<typeof useBookingImports>>;
