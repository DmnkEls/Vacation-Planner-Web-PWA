// Kurzbeschreibung für Restaurants aus den Daten, die schon da sind (OpenStreetMap-Tags, Entfernung, Öffnungsstand).
// Kein Fremdtext und kein Dienst: kostenlos und immer gleich für dieselben Daten (#213).

import type { RestaurantItemDto } from '../api/client';
import { formatDistance } from './restaurants';

export function describeRestaurant(r: Pick<RestaurantItemDto, 'kindLabel' | 'cuisineLabel' | 'distanceM' | 'openNow'>): string {
  const cuisine = r.cuisineLabel ? ` mit ${r.cuisineLabel}` : '';
  const open = r.openNow === true ? ' Jetzt geöffnet.' : r.openNow === false ? ' Jetzt geschlossen.' : '';
  return `${r.kindLabel}${cuisine}, ${formatDistance(r.distanceM)} von der Unterkunft.${open}`;
}
