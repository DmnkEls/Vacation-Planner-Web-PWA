import { api, type TripDto } from '../api/client';
import { packingRequest } from './packingSuggestions';

/**
 * Packvorschläge gleich nach dem Anlegen oder Ändern der Reise vormerken (#151), damit das Sprachmodell sie im
 * Hintergrund erstellt und sie beim ersten Blick auf die Packliste schon da sind. Still: Fehler stören nicht.
 */
export async function prefetchPackingSuggestions(trip: Pick<TripDto, 'id' | 'destination' | 'startDate' | 'endDate' | 'latitude' | 'longitude'>): Promise<void> {
  try {
    if (!trip.destination || !trip.startDate || !trip.endDate) return;
    const climate = trip.latitude != null && trip.longitude != null
      ? await api.climate(trip.latitude, trip.longitude, trip.startDate, trip.endDate).catch(() => null)
      : null;
    const activities = await api.listActivities(trip.id).catch(() => []);
    const req = packingRequest(trip, climate, activities.map((a) => a.title), []);
    if (req) await api.packingSuggestions(req);
  } catch {
    // Vorschläge sind ein Extra – die Reise ist gespeichert
  }
}
