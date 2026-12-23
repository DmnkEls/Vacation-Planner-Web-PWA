import { describe, expect, it } from 'vitest';
import { clearHomeAddress, HOME_ADDRESS_KEY, loadHomeAddress, saveHomeAddress, transferDestination } from './homeAddress';

function memory(): Storage {
  const m = new Map<string, string>();
  return {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => void m.set(k, v),
    removeItem: (k: string) => void m.delete(k),
  } as unknown as Storage;
}

const home = { label: 'Bochum', latitude: 51.48, longitude: 7.22 };
const hotel = { name: 'Hotel Las Palmas', latitude: 28.1, longitude: -15.43 };

describe('Meine Adresse', () => {
  it('speichert und lädt nur auf dem Gerät', () => {
    const s = memory();
    expect(loadHomeAddress(s)).toBeNull();
    saveHomeAddress(home, s);
    expect(loadHomeAddress(s)).toEqual(home);
    clearHomeAddress(s);
    expect(loadHomeAddress(s)).toBeNull();
  });

  it('ignoriert beschädigte Einträge', () => {
    const s = memory();
    s.setItem(HOME_ADDRESS_KEY, '{kaputt');
    expect(loadHomeAddress(s)).toBeNull();
    s.setItem(HOME_ADDRESS_KEY, JSON.stringify({ label: 'X', latitude: 'nein' }));
    expect(loadHomeAddress(s)).toBeNull();
  });

  it('Rückflug nach Düsseldorf zielt auf zu Hause, nicht auf das Hotel', () => {
    const dus = { lat: 51.29, lon: 6.77 };
    expect(transferDestination(dus, [hotel], home)?.name).toBe('Zu Hause');
  });

  it('Ankunft auf der Insel zielt auf das Hotel', () => {
    const lpa = { lat: 28.45, lon: -16.34 };
    expect(transferDestination(lpa, [hotel], home)?.name).toBe('Hotel Las Palmas');
  });

  it('ohne Adresse bleibt es bei der nächsten Unterkunft', () => {
    expect(transferDestination({ lat: 28.45, lon: -16.34 }, [hotel], null)?.name).toBe('Hotel Las Palmas');
  });

  it('Strecken über 300 km bekommen keinen Vorschlag', () => {
    const far = { lat: 40.4, lon: -3.7 };
    expect(transferDestination(far, [hotel], null)).toBeNull();
  });
});
