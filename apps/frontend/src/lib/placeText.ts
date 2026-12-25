// Kurzbeschreibung für Restaurants aus den Daten, die schon da sind (OpenStreetMap-Tags, Entfernung, Öffnungsstand).
// Kein Fremdtext und kein Dienst: kostenlos und immer gleich für dieselben Daten (#213).

import type { RestaurantItemDto } from '../api/client';
import { formatDistance } from './restaurants';

export function describeRestaurant(r: Pick<RestaurantItemDto, 'kindLabel' | 'cuisineLabel' | 'distanceM' | 'openNow'>): string {
  // Eigenschaftswörter schreibt der Server klein; „Pizza“ und „Steakhaus“ stehen schon in der Zeile darüber
  const kinds = (r.cuisineLabel ?? '').split(',').map((s) => s.trim()).filter((s) => /^\p{Ll}/u.test(s)).map((s) => `${s}er`);
  const cuisine = kinds.length ? ` mit ${[kinds.slice(0, -1).join(', '), kinds.at(-1)].filter(Boolean).join(' und ')} Küche` : '';
  const open = r.openNow === true ? ' Jetzt geöffnet.' : r.openNow === false ? ' Jetzt geschlossen.' : '';
  return `${r.kindLabel}${cuisine}, ${formatDistance(r.distanceM)} von der Unterkunft.${open}`;
}
