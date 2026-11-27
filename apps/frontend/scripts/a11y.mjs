// Barrierefreiheits-Check (axe-core) gegen den Mock-Modus. Bricht bei „serious"/„critical" ab.
// CI: npm i --no-save playwright @axe-core/playwright && node scripts/a11y.mjs
import { chromium } from 'playwright';
import AxeBuilder from '@axe-core/playwright';

const base = process.env.BASE_URL ?? 'http://localhost:4173';
const pages = ['/login', '/', '/calendar', '/trips/t1', '/trips/t1/costs', '/trips/t1/packing', '/trips/t1/people', '/trips/t2', '/trips/t3'];

const browser = await chromium.launch();
let failures = 0;
for (const scheme of ['light', 'dark']) {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, colorScheme: scheme, locale: 'de-DE' });
  for (const path of pages) {
    const page = await ctx.newPage();
    await page.goto(base + path, { waitUntil: 'networkidle' });
    await page.waitForTimeout(300);
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
    for (const v of violations) {
      const blocking = v.impact === 'serious' || v.impact === 'critical';
      if (blocking) failures++;
      console.log(`${blocking ? '✖' : '·'} [${scheme}] ${path} ${v.id} (${v.impact}): ${v.help}`);
      for (const n of v.nodes.slice(0, 3)) console.log(`    ${n.target.join(' ')}  ${(n.failureSummary ?? '').split('\n')[1] ?? ''}`);
    }
    await page.close();
  }
  await ctx.close();
}
await browser.close();
console.log(failures ? `${failures} blockierende Verstöße` : 'Keine blockierenden Verstöße');
process.exit(failures ? 1 : 0);
