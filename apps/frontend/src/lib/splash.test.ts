// @vitest-environment happy-dom
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { runInNewContext } from 'node:vm';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { holdSplash, INTRO_MS, LATE_MS, QUICK_WAVE_MS, STORE_KEY, WAVE_MS } from './splash';

const splash = () => document.getElementById('vp-splash');
const bar = () => document.getElementById('vp-splash-bar');
const wave = () => splash()!.style.getPropertyValue('--wave');

/** Stand der Animationen: happy-dom spielt keine ab. */
function playedFor(ms: number) {
  splash()!.getAnimations = () => [{ currentTime: ms } as unknown as Animation];
}

function animation(type: 'animationstart' | 'animationend', animationName: string) {
  splash()!.dispatchEvent(Object.assign(new Event(type), { animationName }));
}

describe('Startbild', () => {
  let automated = false;
  let calm = false;

  beforeEach(() => {
    vi.useFakeTimers();
    automated = false;
    calm = false;
    vi.spyOn(navigator, 'webdriver', 'get').mockImplementation(() => automated);
    vi.spyOn(window, 'matchMedia').mockImplementation((query) => ({ matches: calm && query.includes('reduced-motion') }) as MediaQueryList);
    document.head.innerHTML = '<meta id="vp-splash-bar" name="theme-color" content="#ff6a4d">';
    document.body.innerHTML = '<div id="vp-splash"><div class="drop"></div></div><div id="app"></div>';
    playedFor(0);
  });
  afterEach(() => {
    document.documentElement.removeAttribute('style');
    sessionStorage.clear();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('wartet mit der Welle, bis der Koffer gelandet ist', () => {
    const showApp = holdSplash();
    playedFor(500);
    showApp();
    vi.advanceTimersByTime(INTRO_MS - 501);
    expect(splash()!.className).toBe('');
    vi.advanceTimersByTime(1);
    expect(splash()!.className).toBe('go');
    expect(wave()).toBe(`${WAVE_MS}ms`);
  });

  it('zeigt die App sofort, wenn sie länger gebraucht hat als der Koffer', () => {
    const showApp = holdSplash();
    vi.advanceTimersByTime(5000);
    expect(splash()!.className).toBe(''); // ohne Ansage bleibt der Koffer
    playedFor(5000);
    showApp();
    vi.advanceTimersByTime(0);
    expect(splash()!.className).toBe('go');
  });

  it('spült nach langem Warten schneller, auch die Statusleiste zieht mit', () => {
    const showApp = holdSplash();
    playedFor(LATE_MS + 1);
    showApp();
    vi.advanceTimersByTime(0);
    expect(wave()).toBe(`${QUICK_WAVE_MS}ms`);
    animation('animationstart', 'vp-flood');
    vi.advanceTimersByTime(QUICK_WAVE_MS * 0.5);
    expect(bar()!.getAttribute('content')).toBe('#0a5be0');
    vi.advanceTimersByTime(QUICK_WAVE_MS * 0.4);
    expect(bar()).toBeNull();
  });

  it('färbt die Statusleiste mit und räumt nach der Welle auf', () => {
    const showApp = holdSplash();
    playedFor(INTRO_MS);
    showApp();
    vi.advanceTimersByTime(0);
    animation('animationstart', 'vp-flood');
    vi.advanceTimersByTime(600);
    expect(bar()!.getAttribute('content')).toBe('#0a5be0');
    animation('animationend', 'vp-drop'); // andere Animationen beenden das Startbild nicht
    expect(splash()).not.toBeNull();
    vi.advanceTimersByTime(500);
    expect(bar()).toBeNull(); // ab jetzt gelten wieder die Farben für hell und dunkel
    animation('animationend', 'vp-flood');
    expect(splash()).toBeNull();
  });

  it('verschwindet auch, wenn die Welle nicht läuft (Tab im Hintergrund)', () => {
    const showApp = holdSplash();
    showApp();
    vi.advanceTimersByTime(INTRO_MS + 3000);
    expect(splash()).toBeNull();
    expect(bar()).toBeNull();
  });

  it('bleibt bei reduzierter Bewegung stehen und verschwindet ohne Welle', () => {
    calm = true;
    const showApp = holdSplash();
    expect(splash()).not.toBeNull();
    showApp();
    expect(splash()).toBeNull();
  });

  it('läuft nicht in automatisierten Tests', () => {
    automated = true;
    const showApp = holdSplash();
    expect(splash()).toBeNull();
    expect(bar()).toBeNull();
    showApp();
  });

  describe('beim Neuladen für die Anmeldung', () => {
    const stored = () => JSON.parse(sessionStorage.getItem(STORE_KEY)!) as { ms: number; at: number };

    /** public/start.js wie vor dem ersten Bild der nächsten Seite. */
    function nextPage(storage: Pick<Storage, 'getItem'> = sessionStorage) {
      document.documentElement.removeAttribute('style');
      runInNewContext(readFileSync(resolve(__dirname, '../../public/start.js'), 'utf8'), { document, sessionStorage: storage, Date });
      return document.documentElement.style.getPropertyValue('--vp-since');
    }

    it('läuft es dort weiter, wo es war, auch beim zweiten Mal', () => {
      holdSplash();
      playedFor(640.4);
      window.dispatchEvent(new Event('pagehide'));
      vi.advanceTimersByTime(300);
      expect(nextPage()).toBe('-640ms');

      // Der Stand zählt weiter: 640 ms von vorher und 200 ms auf dieser Seite
      const showApp = holdSplash();
      playedFor(200);
      showApp();
      vi.advanceTimersByTime(INTRO_MS - 841);
      expect(splash()!.className).toBe('');
      vi.advanceTimersByTime(1);
      expect(splash()!.className).toBe('go');
    });

    it('fällt der Koffer nicht noch einmal, wenn die App schon zu sehen war', () => {
      const showApp = holdSplash();
      showApp();
      vi.advanceTimersByTime(INTRO_MS + 3000);
      window.dispatchEvent(new Event('pagehide'));
      expect(stored().ms).toBe(INTRO_MS);
    });

    it('beginnt es nach einer Pause von vorn, etwa nach der Anmeldeseite', () => {
      holdSplash();
      playedFor(900);
      window.dispatchEvent(new Event('pagehide'));
      vi.advanceTimersByTime(4000);
      expect(nextPage()).toBe('');
    });

    it('beginnt es ohne Speicher von vorn', () => {
      expect(nextPage({ getItem: () => { throw new Error('gesperrt'); } })).toBe('');
      expect(nextPage({ getItem: () => null })).toBe('');
      expect(nextPage({ getItem: () => 'kaputt' })).toBe('');
    });
  });

  it('passt zur Startseite: gleiche Namen, Skript vor dem ersten Bild', () => {
    const html = readFileSync(resolve(__dirname, '../../index.html'), 'utf8');
    expect(html).toContain('id="vp-splash-bar" name="theme-color"');
    expect(html).toContain('#vp-splash.go .flood { animation: vp-flood var(--wave)');
    expect(html.indexOf('<script src="/start.js"></script>')).toBeLessThan(html.indexOf('</head>'));
    expect(html).not.toMatch(/<script>/); // die Content-Security-Policy ließe es nicht laufen
  });
});
