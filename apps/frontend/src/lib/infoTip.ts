// Info-Kreise (#51): Es ist immer nur ein Kreis offen. Jeder Kreis meldet sich beim Öffnen hier und
// schließt damit einen evtl. anderen offenen Kreis – die Komponenten kennen sich dafür nicht gegenseitig.
type Close = () => void;

let open: Close | null = null;

/** Meldet einen Kreis als offen; ein anderer offener Kreis wird vorher geschlossen. */
export function claimOpen(close: Close): void {
  if (open && open !== close) open();
  open = close;
}

/** Meldet einen Kreis als geschlossen, wenn er der offene war. */
export function releaseOpen(close: Close): void {
  if (open === close) open = null;
}

let sequence = 0;

/** Fortlaufende Nummer für die feste Id eines Kreises (einmal je Kreis vergeben). */
export function nextTipId(): number {
  return ++sequence;
}
