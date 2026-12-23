// Transfer mit Direktfahrten (#17): Uhrzeiten als Ortszeit ohne Zone („2027-05-14T09:20“), so wie am Aushang.
import type { DirectRidesDto } from '../api/client';
import { formatDate, parseIsoDate } from './format';

/** Zeit bis zum Ausgang nach der Ankunft, in Minuten: Aussteigen, Koffer, Wege. */
export const AFTER_ARRIVAL = { flight: 45, other: 10 } as const;
/** So viel früher vor der Abfahrt da sein, in Minuten. */
export const BEFORE_DEPARTURE = { flight: 120, other: 15 } as const;

export function shiftLocal(at: string, minutes: number): string {
  return new Date(Date.parse(`${at.slice(0, 16)}Z`) + minutes * 60_000).toISOString().slice(0, 16);
}

/** Vorschlag: frühestens am Ausgang bzw. spätestens am Flughafen. */
export function defaultMoment(at: string, arriveBy: boolean, flight: boolean): string {
  const kind = flight ? 'flight' : 'other';
  return arriveBy ? shiftLocal(at, -BEFORE_DEPARTURE[kind]) : shiftLocal(at, AFTER_ARRIVAL[kind]);
}

/** Eingegebene Uhrzeit mit dem passenden Tag: nie vor der Ankunft, nie nach der Abfahrt. */
export function momentFor(at: string, time: string, arriveBy: boolean): string {
  const same = `${at.slice(0, 10)}T${time}`;
  if (arriveBy) return same > at.slice(0, 16) ? shiftLocal(same, -1440) : same;
  return same < at.slice(0, 16) ? shiftLocal(same, 1440) : same;
}

export function minutesBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to.slice(0, 16)}Z`) - Date.parse(`${from.slice(0, 16)}Z`)) / 60_000);
}

/** „45 Min.“, ab einer Stunde „2 Std.“ oder „2 Std. 10 Min.“ */
export function spanLabel(minutes: number): string {
  if (minutes < 60) return `${minutes} Min.`;
  const rest = minutes % 60;
  return `${Math.floor(minutes / 60)} Std.${rest ? ` ${rest} Min.` : ''}`;
}

const MODES: Record<string, string> = { BUS: 'Bus', TRAM: 'Straßenbahn', METRO: 'U-Bahn', RAIL: 'Bahn', FERRY: 'Fähre', OTHER: 'Linie' };

/** „Bus 25 Richtung Strand“; lange Liniennamen stehen für sich, sonst hieße es „Bus Aerobus“. */
export function rideLabel(r: DirectRidesDto['rides'][number]): string {
  const line = !r.line ? MODES[r.mode] ?? 'Linie' : r.line.length <= 5 ? `${MODES[r.mode] ?? 'Linie'} ${r.line}` : r.line;
  return r.headsign ? `${line} Richtung ${r.headsign}` : line;
}

export function comparedText(rides: DirectRidesDto): { title: string; note: string } | null {
  if (!rides.comparedDay) return null;
  const weekday = parseIsoDate(rides.comparedDay).toLocaleDateString('de-DE', { weekday: 'long' });
  return {
    title: `Fahrplan für den ${formatDate(rides.windowStart.slice(0, 10))} noch nicht da`,
    note: `Zum Vergleich: Fahrten an einem ${weekday} im aktuellen Fahrplan`,
  };
}
