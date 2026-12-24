// Anmelden mit Fingerabdruck: Kann dieses Gerät Passkeys mit eigener Sperre (Fingerabdruck, Gesicht, PIN)?
import { config } from '../config';

export async function passkeyPossible(): Promise<boolean> {
  if (config.mock) return true; // Beispieldaten: Zeile immer zeigen
  try {
    return await window.PublicKeyCredential?.isUserVerifyingPlatformAuthenticatorAvailable?.() ?? false;
  } catch {
    return false;
  }
}

/** Meldung nach der Rückkehr von Keycloak; beim Abbrechen gibt es nichts zu sagen. */
export function passkeyMessage(result: 'success' | 'cancelled' | 'error' | null): string {
  if (result === 'success') return 'Eingerichtet. Auf der Anmeldeseite tippst du künftig auf „Mit Fingerabdruck anmelden“.';
  if (result === 'error') return 'Der Fingerabdruck wurde nicht eingerichtet. Bitte versuch es noch einmal.';
  return '';
}
