import { ref, watch, type Ref } from 'vue';
import { api, type DrivingRouteDto, type RouteDto } from '../api/client';
import { carEnds } from './driving';

/** Straßenrouten der Autofahrten je Strecken-ID. Kommt getrennt von der Liste; ein Fehler bleibt leise. */
export function useDriving(routes: Ref<RouteDto[]>) {
  const driving = ref<Map<string, DrivingRouteDto>>(new Map());
  let run = 0;
  watch(() => routes.value.map((r) => ({ id: r.id, ends: carEnds(r) })).filter((x) => x.ends), async (cars, before) => {
    if (JSON.stringify(cars) === JSON.stringify(before)) return;
    const mine = ++run;
    const next = new Map<string, DrivingRouteDto>();
    driving.value = next;
    // Nacheinander: Die Dienste dahinter erlauben eine Anfrage je Sekunde.
    for (const { id, ends } of cars) {
      try {
        const found = await api.drivingRoute(ends!.from, ends!.to);
        if (mine !== run) return;
        next.set(id, found);
        driving.value = new Map(next);
      } catch {
        if (mine !== run) return; // offline oder älterer Server: Die Strecke zeigt nur ihre eingetragenen Zeiten
      }
    }
  }, { immediate: true });
  return driving;
}
