// MapLibre braucht WebGL, das die Testumgebung nicht hat. Der Ersatz merkt sich Quellen, Ebenen und Marker,
// damit Tests prüfen können, was die Karte zeichnen würde.
type Handler = (...args: unknown[]) => void;

export const created: Map[] = [];
/** Alle Marker in Reihenfolge des Anlegens – ihr Element nimmt Klicks wie auf der echten Karte. */
export const markers: Marker[] = [];

class Evented {
  private handlers: Record<string, Handler[]> = {};
  on(event: string, a: unknown, b?: unknown) {
    const fn = (typeof a === 'function' ? a : b) as Handler;
    (this.handlers[event] ??= []).push(fn);
    return this;
  }
  once(event: string, fn: Handler) { return this.on(event, fn); }
  off() { return this; }
  fire(event: string, ...args: unknown[]) { (this.handlers[event] ?? []).forEach((h) => h(...args)); }
}

class Source {
  data: unknown;
  constructor(data: unknown) { this.data = data; }
  setData(data: unknown) { this.data = data; return this; }
}

export class Map extends Evented {
  sources: Record<string, Source> = {};
  layers: string[] = [];
  options: unknown;
  constructor(options: unknown) {
    super();
    this.options = options;
    created.push(this);
    setTimeout(() => this.fire('load'), 0);
  }
  addSource(id: string, spec: { data?: unknown }) { this.sources[id] = new Source(spec.data); return this; }
  getSource(id: string) { return this.sources[id]; }
  addLayer(layer: { id: string }) { this.layers.push(layer.id); return this; }
  getLayer(id: string) { return this.layers.includes(id) ? { id } : undefined; }
  removeLayer(id: string) { this.layers = this.layers.filter((l) => l !== id); return this; }
  removeSource(id: string) { delete this.sources[id]; return this; }
  setLayoutProperty() { return this; }
  setPaintProperty() { return this; }
  setFilter() { return this; }
  setStyle() { setTimeout(() => this.fire('style.load'), 0); return this; }
  addControl() { return this; }
  fitBounds() { return this; }
  flyTo() { return this; }
  easeTo() { return this; }
  jumpTo() { return this; }
  setCenter() { return this; }
  setZoom() { return this; }
  getZoom() { return 10; }
  getCenter() { return { lng: 0, lat: 0 }; }
  getCanvas() { return { style: {} as Record<string, string> }; }
  getContainer() { return document.createElement('div'); }
  isStyleLoaded() { return true; }
  loaded() { return true; }
  resize() { return this; }
  remove() { return undefined; }
  queryRenderedFeatures() { return []; }
}

export class Marker {
  lngLat: unknown;
  element: HTMLElement;
  constructor(public options: { element?: HTMLElement } = {}) {
    this.element = options.element ?? document.createElement('div');
    markers.push(this);
  }
  setLngLat(l: unknown) { this.lngLat = l; return this; }
  setPopup() { return this; }
  addTo() { return this; }
  remove() { return this; }
  getElement() { return this.element; }
  togglePopup() { return this; }
}

export class Popup {
  setHTML() { return this; }
  setText() { return this; }
  setDOMContent() { return this; }
  setLngLat() { return this; }
  addTo() { return this; }
  remove() { return this; }
}

export class LngLatBounds {
  points: unknown[] = [];
  constructor(a?: unknown, b?: unknown) { if (a) this.points.push(a); if (b) this.points.push(b); }
  extend(p: unknown) { this.points.push(p); return this; }
  isEmpty() { return this.points.length === 0; }
}

export class NavigationControl {}
export class AttributionControl {}
export class GeolocateControl extends Evented {}

export default { Map, Marker, Popup, LngLatBounds, NavigationControl, AttributionControl, GeolocateControl };
