// Erzeugt alle Symbole aus einer Zeichnung: node scripts/icons.mjs (braucht Playwright wie screenshots.mjs)
// Sieht das Symbol danach anders aus, brauchen die Dateien app-*.png neue Namen (vite.config.ts): Chrome erkennt ein
// geändertes Symbol installierter Apps nur an der Adresse. Mehr dazu in DESIGN.md, „Logo, Startbild und Ladeanzeige“.
import { writeFileSync } from 'node:fs';
import { chromium } from 'playwright';

const PUBLIC = new URL('../public/', import.meta.url);
const LOGIN = new URL('../../../infra/docker/keycloak-image/theme/vacation/login/resources/img/', import.meta.url);
const CORAL = '#ff6a4d';
const WHITE = '#f7f9fd';

/** Welle aus `n` Bögen auf Höhe y, nach unten bis `floor` gefüllt. */
const wave = (x, y, half, height, n, floor, color) =>
  `<path fill="${color}" d="M${x} ${y}q${half / 2}-${height} ${half} 0${`t${half} 0`.repeat(n - 1)}V${floor}H${x}z"/>`;

/** Der Koffer, Ursprung in der Mitte. Dieselben Maße nutzt .suitcase in src/style.css. */
const suitcase = `<clipPath id="k"><rect x="-164" y="-121" width="328" height="242" rx="58"/></clipPath>
<path d="M-66-111v-38a36 36 0 0 1 36-36h60a36 36 0 0 1 36 36v38" fill="none" stroke="${WHITE}" stroke-width="28"/>
<g clip-path="url(#k)"><path fill="#ffd9a0" d="M-164-121h328v242h-328z"/><circle cy="11" r="80" fill="#fff6d8"/>
${wave(-276, 35, 64, 34, 8, 121, '#2c96ff')}
${wave(-214, 75, 64, 34, 6, 121, '#0a5be0')}</g>
<rect x="-158" y="-115" width="316" height="230" rx="52" fill="none" stroke="${WHITE}" stroke-width="24"/>`;

/** Kachel mit Koffer; ohne Rundung füllt sie das ganze Quadrat (Android und iOS schneiden selbst zu). */
const tile = ({ radius = 0, scale = 1 } = {}) =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><rect width="512" height="512" rx="${radius}" fill="${CORAL}"/>
<g transform="translate(256 ${256 + 31 * scale}) scale(${scale})">${suitcase}</g></svg>\n`;

/** Statusleiste: Android nimmt nur die Form, deshalb einfarbig auf durchsichtigem Grund. */
const badge = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 96 96" fill="none" stroke="#fff" stroke-linecap="round" stroke-linejoin="round">
<path stroke-width="8" d="M35 27v-7a7 7 0 0 1 7-7h12a7 7 0 0 1 7 7v7"/><rect x="11" y="27" width="74" height="56" rx="13" stroke-width="8"/>
<path stroke-width="7" d="M27 58q7-12 14 0t14 0 14 0"/></svg>`;

/** Vorschau geteilter Links: Das Wichtige steht mittig, manche Chat-Apps zeigen nur ein Quadrat. */
const preview = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 630"><rect width="1200" height="630" fill="${CORAL}"/>
${wave(-150, 560, 120, 52, 14, 640, '#7cc4ff')}<g transform="translate(600 262) scale(1.02)">${suitcase}</g>
<text x="600" y="488" text-anchor="middle" font-family="-apple-system, 'Segoe UI', Roboto, sans-serif" font-weight="700" font-size="76" letter-spacing="-1.4" fill="#fff">Vacation Planner</text>
${wave(-60, 584, 120, 52, 14, 640, '#2c96ff')}${wave(-200, 610, 120, 52, 14, 640, '#0a5be0')}</svg>`;

/** favicon.ico aus fertigen PNG-Bildern: Kopf, je Größe ein Eintrag, dann die Bilder. */
function ico(images) {
  const head = Buffer.alloc(6 + 16 * images.length);
  head.writeUInt16LE(1, 2);
  head.writeUInt16LE(images.length, 4);
  let offset = head.length;
  images.forEach(([size, png], i) => {
    const at = 6 + 16 * i;
    head.writeUInt8(size, at);
    head.writeUInt8(size, at + 1);
    head.writeUInt16LE(1, at + 4);
    head.writeUInt16LE(32, at + 6);
    head.writeUInt32LE(png.length, at + 8);
    head.writeUInt32LE(offset, at + 12);
    offset += png.length;
  });
  return Buffer.concat([head, ...images.map(([, png]) => png)]);
}

const rounded = tile({ radius: 115 });
const browser = await chromium.launch();
const page = await browser.newPage();
async function png(svg, width, height = width) {
  await page.setViewportSize({ width, height });
  await page.setContent(`<style>* { margin: 0 } svg { display: block; width: ${width}px; height: ${height}px }</style>${svg}`);
  return page.screenshot({ omitBackground: true });
}

writeFileSync(new URL('favicon.svg', PUBLIC), rounded);
writeFileSync(new URL('app-192.png', PUBLIC), await png(rounded, 192));
writeFileSync(new URL('app-512.png', PUBLIC), await png(rounded, 512));
writeFileSync(new URL('app-maskable-512.png', PUBLIC), await png(tile({ scale: 0.92 }), 512));
writeFileSync(new URL('apple-touch-icon.png', PUBLIC), await png(tile(), 180));
writeFileSync(new URL('badge-96.png', PUBLIC), await png(badge, 96));
writeFileSync(new URL('og-image.png', PUBLIC), await png(preview, 1200, 630));
writeFileSync(new URL('icon.svg', LOGIN), rounded);
writeFileSync(new URL('favicon.ico', LOGIN), ico([[16, await png(rounded, 16)], [32, await png(rounded, 32)], [48, await png(rounded, 48)]]));
await browser.close();
