# Sicherheits-Header für die Seiten der App (#77). Steht in jeder location, die eigene add_header setzt,
# weil nginx add_header aus dem server-Block dort nicht erbt. Keycloak (/auth/) liefert eigene Header.
add_header X-Content-Type-Options "nosniff" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
add_header X-Frame-Options "SAMEORIGIN" always;
add_header Permissions-Policy "camera=(), microphone=(), geolocation=(self)" always;
# Ortssuche fragt Open-Meteo direkt (lib/weather.ts), Fehlerberichte gehen an Sentry (ADR-0027), Kartenkacheln kommen von OpenFreeMap (Reisekarte); alles andere über /api.
add_header Content-Security-Policy "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https://tiles.openfreemap.org; font-src 'self' data:; connect-src 'self' https://geocoding-api.open-meteo.com https://photon.komoot.io https://tiles.openfreemap.org https://*.ingest.sentry.io https://*.ingest.de.sentry.io https://*.ingest.us.sentry.io; frame-src 'self'; worker-src 'self' blob:; manifest-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'self'" always;
