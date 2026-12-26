// Startbild ohne Neuanfang: Für die Anmeldung lädt die App beim Öffnen einmal neu. Das Startbild (index.html) läuft danach dort
// weiter, wo es war; den Stand hat src/lib/splash.ts beim Verlassen der Seite notiert. Läuft vor dem ersten Bild. Eine eigene
// Datei, weil die Sicherheitsregeln (vp-headers.inc) keine Skripte im HTML erlauben.
try {
  const last = JSON.parse(sessionStorage.getItem('vp.start'));
  if (last && Date.now() - last.at < 4000) document.documentElement.style.setProperty('--vp-since', `${-last.ms}ms`);
} catch {
  // Ohne Speicher beginnt das Startbild einfach von vorn
}
