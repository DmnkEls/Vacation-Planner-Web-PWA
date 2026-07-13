# Design System — Vacation Planner

Minimal, editorial restraint (Linear/Notion-adjacent). Not glossy, not generic.
One accent (teal), hairline borders, generous whitespace, tabular numerals.

## Palette
| Token | Wert | Verwendung |
|---|---|---|
| `--color-ink` | `#0b1220` | Überschriften, Haupttext |
| `--color-muted` | `#5b6573` | sekundärer Text |
| `--color-surface` | `#ffffff` | Karten |
| `--color-canvas` | `#f6f7f8` | Seitenhintergrund |
| `--color-line` | `#e7e9ec` | Hairline-Borders |
| `--color-accent` | `#0f766e` | Primary Action, Brand-Mark |
| `--color-accent-strong` | `#115e59` | Hover/Active |

Keine Verläufe, kein Glanz. Akzent sparsam: Primary-Button + Logo-Mark, sonst schwarz/graue Tinte.

## Typografie
- Font-Stack: `ui-sans-serif, system-ui, -apple-system, "Segoe UI", Roboto, Inter, sans-serif` (system = offline-fähig im LAN).
- Titel: 24px / 600 / `letter-spacing -0.01em` · Sektion: 18px / 600 · Body: 16px / 400 · klein: 13px / `muted`.
- Beträge/Daten: `font-variant-numeric: tabular-nums`.

## Spacing / Form
- 4px-Raster. Radien: Karten `16px`, Controls `10px`. 
- Karten-Border: `1px solid line` (kein schwerer Schatten; max. `0 1px 2px rgba(11,18,32,.04)`).
- Touch-Targets ≥ 40px, aber nicht global aufgezwungen.

## Icons
Inline-SVG (Lucide-Stil). **Keine Emojis.**

## Motion
Nur zweckdienlich: `transition: colors .15s` auf interaktiven Elementen. Keine dekorativen Animationen.

## Accepted Debt
- Keine echten Schriften (system stack) – bewusst für Offline-LAN.
- Dark Mode off (später).
