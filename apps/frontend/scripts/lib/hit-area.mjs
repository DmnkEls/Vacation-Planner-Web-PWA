// Trefferflächen-Check gegen DESIGN.md: Bedienelemente sind mindestens 44 × 44 px groß (klickbar).
// Gemessen wird nicht die Box des Elements, sondern wo ein Klick wirklich landet: Punkte knapp
// außerhalb der sichtbaren Box müssen beim selben Bedienelement landen. So zählt die unsichtbare
// Fläche mit, die .chip-btn und .hit-44 über ::before schaffen, und ein Label, das sein Feld
// mit anklickbar macht.
export const MIN_TARGET = 44;

const SELECTOR = 'button, a[href], input, select, textarea, [role="button"], [role="tab"], [role="switch"], [role="checkbox"]';

// Liefert [{ name, width, height, need }]; need ist die unterschrittene Seite ('Höhe' / 'Breite').
// only: Selektor, auf den die Prüfung begrenzt wird (Standard: alle Bedienelemente im Sichtbereich).
export async function hitAreaViolations(page, { only } = {}) {
  return page.evaluate(({ MIN, sel, only }) => {
    // Das Bedienelement, zu dem ein getroffener Knoten gehört (Label führt zu seinem Feld).
    const owner = (node) => {
      for (let n = node; n && n.nodeType === 1; n = n.parentElement) {
        if (n.matches(sel)) return n;
        if (n.tagName === 'LABEL') {
          const c = n.control ?? (n.htmlFor ? document.getElementById(n.htmlFor) : null);
          if (c) return c;
        }
      }
      return null;
    };
    const inside = (x, y) => x >= 0 && y >= 0 && x < innerWidth && y < innerHeight;
    const describe = (el) =>
      el.getAttribute('aria-label') ??
      (el.innerText || el.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 30) ??
      el.tagName.toLowerCase();
    const problems = [];
    for (const el of document.querySelectorAll(only ?? sel)) {
      const r = el.getBoundingClientRect();
      if (!r.width || !r.height) continue;
      const style = getComputedStyle(el);
      if (style.visibility === 'hidden' || style.pointerEvents === 'none') continue;
      const cx = r.left + r.width / 2;
      const cy = r.top + r.height / 2;
      // Verdecktes (z. B. hinter einem offenen Fenster) ist hier nicht messbar.
      if (!inside(cx, cy) || owner(document.elementFromPoint(cx, cy)) !== el) continue;
      const probes = [];
      // Gegentest 1 px innerhalb der angestrebten 44-px-Fläche: dort muss der Klick noch das Element treffen.
      if (r.height < MIN) {
        const d = Math.max(0, (MIN - r.height) / 2 - 1);
        probes.push([cx, r.top - d], [cx, r.bottom + d]);
      }
      if (r.width < MIN) {
        const d = Math.max(0, (MIN - r.width) / 2 - 1);
        probes.push([r.left - d, cy], [r.right + d, cy]);
      }
      if (probes.some(([x, y]) => !inside(x, y))) continue; // am Rand des Sichtbereichs nicht messbar
      if (probes.every(([x, y]) => owner(document.elementFromPoint(x, y)) === el)) continue;
      problems.push({
        name: describe(el),
        width: Math.round(r.width),
        height: Math.round(r.height),
        need: r.height < MIN ? 'Höhe' : 'Breite',
      });
    }
    return problems;
  }, { MIN: MIN_TARGET, sel: SELECTOR, only });
}
