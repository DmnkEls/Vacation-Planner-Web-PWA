import { api, type AccommodationOptionDto, type ClimateDto, type TripDto } from '../api/client';
import { packingRequest } from './packingSuggestions';
import { mainSegment, weatherSegments } from './weather';

type Dates = Pick<TripDto, 'id' | 'startDate' | 'endDate' | 'latitude' | 'longitude'>;

/**
 * Typisches Wetter für die Packliste – an der Unterkunft mit den meisten Tagen, erst ohne eine am Reiseziel. Die Mitte
 * von Gran Canaria liegt auf 1.700 Metern und ist zehn Grad kälter als die Küste.
 */
export async function packingClimate(trip: Dates): Promise<ClimateDto | null> {
  if (trip.latitude == null || trip.longitude == null || !trip.startDate || !trip.endDate) return null;
  const stays = await api.listAccommodation(trip.id).catch(() => [] as AccommodationOptionDto[]);
  const place = mainSegment(weatherSegments({ latitude: trip.latitude, longitude: trip.longitude }, stays, { from: trip.startDate, to: trip.endDate }));
  return place ? api.climate(place.lat, place.lon, trip.startDate, trip.endDate).catch(() => null) : null;
}

/**
 * Packvorschläge gleich nach dem Anlegen oder Ändern der Reise vormerken (#151), damit das Sprachmodell sie im
 * Hintergrund erstellt und sie beim ersten Blick auf die Packliste schon da sind. Still: Fehler stören nicht.
 */
export async function prefetchPackingSuggestions(trip: Dates & Pick<TripDto, 'destination'>): Promise<void> {
  try {
    if (!trip.destination || !trip.startDate || !trip.endDate) return;
    const climate = await packingClimate(trip);
    const activities = await api.listActivities(trip.id).catch(() => []);
    const req = packingRequest(trip, climate, activities.map((a) => a.title), []);
    if (req) await api.packingSuggestions(req);
  } catch {
    // Vorschläge sind ein Extra – die Reise ist gespeichert
  }
}
