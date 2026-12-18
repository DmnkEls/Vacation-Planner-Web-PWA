// Ende-zu-Ende gegen den echten NAS-Stack (#81): echter Keycloak-Login, echtes Backend, Produktions-Build.
// Die Screenshots und die a11y-Prüfung laufen gegen die Mock-API – Abweichungen zwischen Mock und Backend
// fallen nur hier auf. Läuft in smoke-test.sh nach Phase 1 mit dem dort angelegten Testkonto.
//
//   APP_URL=https://localhost:18443 SMOKE_CREDENTIALS=/tmp/creds.json node e2e-smoke.mjs
//
// Ablauf: Anmelden → Trip öffnen → Packlisteneintrag anlegen → offline abhaken (Warteschlange) →
// wieder online (Sync) → neu laden: Haken kommt vom Server. Danach eine Ausgabe erfassen.
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';

// Playwright kommt aus den Dev-Abhängigkeiten des Frontends (npm ci in apps/frontend)
const require = createRequire(new URL('../../../apps/frontend/package.json', import.meta.url));
const { chromium } = require('playwright');

const APP_URL = process.env.APP_URL;
const { username, password, trip } = JSON.parse(readFileSync(process.env.SMOKE_CREDENTIALS, 'utf8'));
const ITEM = `E2E-${Date.now().toString(36)}`;
let failed = 0;
const step = async (name, fn) => {
  try {
    await fn();
    console.log(`  ✔ ${name}`);
  } catch (e) {
    failed++;
    console.log(`  ✘ ${name}: ${String(e.message ?? e).split('\n')[0]}`);
    throw e;
  }
};

const browser = await chromium.launch();
// Selbst signiertes Zertifikat des Stacks
const context = await browser.newContext({ ignoreHTTPSErrors: true, locale: 'de-DE', viewport: { width: 390, height: 844 } });
const page = await context.newPage();
const errors = [];
// Service Worker lässt sich mit dem selbst signierten Zertifikat des Test-Stacks nicht registrieren – erwartet
page.on('pageerror', (e) => { if (!/ServiceWorker/.test(e.message)) errors.push(e.message); });

try {
  await step('Anmeldung über Keycloak', async () => {
    await page.goto(APP_URL + '/');
    await page.getByRole('button', { name: /anmelden/i }).first().click();
    await page.locator('#username').fill(username);
    await page.locator('#password').fill(password);
    await page.locator('#kc-login').click();
    // Trips stehen als Zeilen-Knöpfe in der Liste (TripsView)
    await page.getByRole('button', { name: new RegExp(trip) }).first().waitFor({ timeout: 20000 });
  });

  await step('Trip öffnen und Packliste aufrufen', async () => {
    await page.getByRole('button', { name: new RegExp(trip) }).first().click();
    // Die Übersicht gruppiert die Kacheln (Planen, Geld, Mitnehmen); Packliste liegt in „Mitnehmen“ und ist eingeklappt.
    const group = page.getByRole('button', { name: /^Mitnehmen/ }).first();
    if ((await group.getAttribute('aria-expanded')) !== 'true') await group.click();
    await page.getByRole('link', { name: /^Packliste/ }).first().click();
    await page.getByPlaceholder('Neuer Eintrag').waitFor();
    // Erst anlegen, wenn die Liste geladen ist: sonst überschreibt die noch laufende erste Abfrage (leere Liste)
    // den eben angelegten Eintrag in der Anzeige (Lauf auf main vom 02.12., 05:51)
    await page.getByText('Noch nichts auf der Liste').waitFor();
  });

  await step('Eintrag anlegen (online)', async () => {
    await page.getByPlaceholder('Neuer Eintrag').fill(ITEM);
    await page.getByRole('button', { name: 'Hinzufügen' }).click();
    await page.getByRole('button', { name: ITEM, exact: true, pressed: false }).waitFor();
  });

  await step('Offline abhaken – landet in der Warteschlange', async () => {
    await context.setOffline(true);
    await page.getByRole('button', { name: ITEM, exact: true }).click();
    await page.getByRole('button', { name: ITEM, exact: true, pressed: true }).waitFor();
    await page.getByText(/Offline\./).waitFor();
  });

  await step('Wieder online – Änderung wird gesendet', async () => {
    await context.setOffline(false);
    // Die App sendet beim online-Event; die Hinweise „Offline.“ und „Synchronisiere …“ verschwinden
    // (die Warteschlange liegt seit #76 in IndexedDB, deshalb über die Oberfläche geprüft)
    await page.waitForFunction(() => !/Offline\.|Synchronisiere|wartend/.test(document.body.innerText), null, { timeout: 20000 });
  });

  await step('Neu laden: Haken kommt vom Server', async () => {
    await page.reload();
    await page.getByRole('button', { name: ITEM, exact: true, pressed: true }).waitFor({ timeout: 15000 });
  });

  await step('Keine JavaScript-Fehler', async () => {
    if (errors.length) throw new Error(errors.join(' | '));
  });
} catch {
  // Artefakte sind nicht überall abrufbar: Adresse und sichtbaren Text auch ins Log schreiben
  console.log(`  Seite: ${page.url()}`);
  const text = await page.locator('body').innerText().catch(() => '');
  console.log(`  Text: ${text.replace(/\s+/g, ' ').slice(0, 400)}`);
  if (errors.length) console.log(`  JS-Fehler: ${errors.join(' | ')}`);
  await page.screenshot({ path: process.env.E2E_SCREENSHOT ?? '/tmp/e2e-fehler.png', fullPage: true }).catch(() => {});
} finally {
  await browser.close();
}

console.log(failed ? 'E2E fehlgeschlagen' : 'E2E bestanden');
process.exit(failed ? 1 : 0);
