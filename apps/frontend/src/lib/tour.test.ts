import { describe, expect, it } from 'vitest';
import type { ActivityDto } from '../api/client';
import { checkedActivity, MAX_TOUR_STOPS, tourFormOf, tourFromForm, type ActivityForm, emptyTourStop } from './activities';

function form(over: Partial<ActivityForm> = {}): ActivityForm {
  return {
    date: '2031-04-12', time: '10:00', title: 'Altstadt-Tour', category: 'TOUR', placeName: 'Praça do Comércio',
    latitude: 38.7, longitude: -9.1, amount: '', currency: 'EUR', rate: '', bookingStatus: 'OPEN', link: '', notes: '',
    stops: [], endPlace: '', endLatitude: null, endLongitude: null, ...over,
  };
}

describe('Touren im Formular', () => {
  it('ist nur bei Kategorie Tour eine Tour', () => {
    expect(tourFromForm(form({ category: 'EXCURSION' }))).toBeNull();
    expect(checkedActivity(form({ category: 'EXCURSION' }), 'EUR').tour).toBeNull();
    expect(checkedActivity(form(), 'EUR').tour).toEqual({
      endPlaceName: null, endLatitude: null, endLongitude: null, stops: [],
    });
  });

  it('behält Reihenfolge, Uhrzeit und Notiz und lässt leere Zeilen weg', () => {
    const tour = tourFromForm(form({
      stops: [
        { name: 'Elevador de Santa Justa', latitude: 38.71, longitude: -9.14, time: '10:30', note: ' Ticket vorab ' },
        emptyTourStop(),
        { name: 'Castelo de São Jorge', latitude: null, longitude: null, time: '', note: '' },
      ],
      endPlace: 'Praça do Comércio', endLatitude: 38.7075, endLongitude: -9.1365,
    }));
    expect(tour?.stops.map((s) => s.name)).toEqual(['Elevador de Santa Justa', 'Castelo de São Jorge']);
    expect(tour?.stops[0]).toEqual({ name: 'Elevador de Santa Justa', latitude: 38.71, longitude: -9.14, time: '10:30', note: 'Ticket vorab' });
    expect(tour?.stops[1].time).toBeNull();
    expect(tour?.endPlaceName).toBe('Praça do Comércio');
  });

  it('verlangt einen Namen, eine gültige Uhrzeit und höchstens 20 Stopps', () => {
    expect(() => tourFromForm(form({ stops: [{ ...emptyTourStop(), time: '10:00' }] }))).toThrow('Stopp 1 braucht einen Namen.');
    expect(() => tourFromForm(form({ stops: [{ ...emptyTourStop(), name: 'Hafen', time: '10.30' }] }))).toThrow('10:30');
    const many = Array.from({ length: MAX_TOUR_STOPS + 1 }, (_, i) => ({ ...emptyTourStop(), name: `Stopp ${i}` }));
    expect(() => tourFromForm(form({ stops: many }))).toThrow(`höchstens ${MAX_TOUR_STOPS}`);
  });

  it('verwirft die Koordinaten des Endpunkts, wenn kein Endpunkt gesetzt ist', () => {
    const tour = tourFromForm(form({ endPlace: '  ', endLatitude: 1, endLongitude: 2 }));
    expect(tour?.endLatitude).toBeNull();
    expect(tour?.endLongitude).toBeNull();
  });

  it('füllt das Formular beim Bearbeiten aus der gespeicherten Tour', () => {
    const a = {
      id: 'a1', category: 'TOUR', tour: {
        endPlaceName: 'Hafen', endLatitude: 1, endLongitude: 2,
        stops: [{ name: 'Sé', latitude: 3, longitude: 4, time: '10:30:00', note: null }],
      },
    } as unknown as ActivityDto;
    expect(tourFormOf(a)).toEqual({
      stops: [{ name: 'Sé', latitude: 3, longitude: 4, time: '10:30', note: '' }],
      endPlace: 'Hafen', endLatitude: 1, endLongitude: 2,
    });
  });
});
