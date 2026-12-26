// Startbild (index.html): Der Koffer schaukelt, bis die App bereit ist, dann spült eine Welle sie frei.
// Für die Anmeldung lädt die App beim Öffnen einmal neu (check-sso, auth/keycloak.ts). Damit das Startbild dabei nicht
// von vorn beginnt, notiert diese Datei beim Verlassen der Seite den Stand, und public/start.js setzt dort wieder an.

/** Ab hier ist der Koffer gelandet und der Name zu lesen; früher beginnt die Welle nicht. */
export const INTRO_MS = 1420;
export const STORE_KEY = 'vp.start';

/** Dauer der Welle. Wer schon länger als LATE_MS auf die App gewartet hat, bekommt die schnelle. */
export const WAVE_MS = 1240;
export const QUICK_WAVE_MS = 860;
export const LATE_MS = 1900;

/** Farbe der Statusleiste während der Welle: Erst steht oben das Wasser, dann schon die App (Anteile der Dauer). */
const WATER = '#0a5be0';
const WATER_ON_TOP = 0.44;
const APP_ON_TOP = 0.85;

/** So lange läuft das Startbild schon, über das Neuladen hinweg gezählt. */
function elapsed(splash: Element): number {
  const before = -parseFloat(document.documentElement.style.getPropertyValue('--vp-since')) || 0;
  const running = splash.getAnimations?.({ subtree: true }) ?? [];
  return before + Math.max(0, ...running.map((a) => Number(a.currentTime ?? 0)));
}

/**
 * Hält das Startbild, bis die zurückgegebene Funktion gerufen wird: Sie zeigt die App, sobald der Koffer gelandet ist.
 * Automatisierte Tests und Screenshots laufen ohne Startbild.
 */
export function holdSplash(): () => void {
  const splash = document.getElementById('vp-splash');
  const bar = document.getElementById('vp-splash-bar');
  const clear = () => {
    splash?.remove();
    bar?.remove();
  };
  if (!splash || navigator.webdriver) {
    clear();
    return () => undefined;
  }

  window.addEventListener('pagehide', () => {
    // Ist die App schon zu sehen, steht der Koffer nach einem Neuladen gleich da, statt noch einmal zu fallen
    const ms = splash.isConnected && !splash.classList.contains('go') ? elapsed(splash) : INTRO_MS;
    try {
      sessionStorage.setItem(STORE_KEY, JSON.stringify({ ms: Math.round(ms), at: Date.now() }));
    } catch {
      // Ohne Speicher beginnt das Startbild einfach von vorn
    }
  });

  splash.addEventListener('animationstart', (e) => {
    if (e.animationName !== 'vp-flood') return;
    window.setTimeout(() => bar?.setAttribute('content', WATER), wave * WATER_ON_TOP);
    window.setTimeout(() => bar?.remove(), wave * APP_ON_TOP);
  });
  splash.addEventListener('animationend', (e) => {
    if (e.animationName === 'vp-flood') clear();
  });

  let wave = WAVE_MS;
  let shown = false;
  return () => {
    if (shown) return;
    shown = true;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      clear();
      return;
    }
    const waited = elapsed(splash);
    if (waited > LATE_MS) wave = QUICK_WAVE_MS;
    window.setTimeout(() => {
      splash.style.setProperty('--wave', `${wave}ms`);
      splash.classList.add('go');
      window.setTimeout(clear, 3000); // in einem Tab im Hintergrund läuft die Welle nicht
    }, Math.max(0, INTRO_MS - waited));
  };
}
