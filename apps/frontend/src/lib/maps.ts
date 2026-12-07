// Links zu Google Maps (Wunsch: statt OpenStreetMap). Google zeigt dort auch Bewertungen, Fotos und Öffnungszeiten,
// die es in OpenStreetMap nicht gibt. Name plus Koordinaten, damit Google den richtigen Ort trifft.

export function googleMapsPlaceUrl(name: string, lat: number, lon: number): string {
  const q = `${name} ${lat.toFixed(6)},${lon.toFixed(6)}`;
  return `https://www.google.com/maps/search/?${new URLSearchParams({ api: '1', query: q })}`;
}
