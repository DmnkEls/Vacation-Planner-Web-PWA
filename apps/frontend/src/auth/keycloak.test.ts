import { describe, expect, it } from 'vitest';
import { withoutOidcParams } from './keycloak';

describe('withoutOidcParams', () => {
  it('entfernt Fragment und OIDC-Parameter, behält den Rest', () => {
    expect(withoutOidcParams('/import?shared=1#error=login_required&state=abc')).toBe('/import?shared=1');
    expect(withoutOidcParams('/trips/t1?code=x&state=y&session_state=z&iss=https%3A%2F%2Fa&tab=2')).toBe('/trips/t1?tab=2');
    expect(withoutOidcParams('/')).toBe('/');
    expect(withoutOidcParams('/join/abc')).toBe('/join/abc');
  });
});
