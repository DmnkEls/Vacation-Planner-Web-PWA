package com.dmnkels.vacationplanner.integrations.menus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Preiskategorie €–€€€€ (#116). Ohne Rubriken (die kommen erst mit dem Sprachmodell, #111) nehmen wir das obere
 * Viertel aller Preise als „typisches Hauptgericht“: Getränke und Beilagen ziehen den Median sonst zu weit nach unten.
 * Grenzen in Euro: bis 12 → €, bis 25 → €€, bis 45 → €€€, darüber €€€€.
 */
public final class PriceLevel {

    static final int MIN_PRICES = 5;

    private PriceLevel() {
    }

    /** Oberes Viertel (75. Perzentil, nächster Rang) der Preise; {@code null} bei weniger als {@value #MIN_PRICES}. */
    public static BigDecimal typical(List<BigDecimal> prices) {
        if (prices.size() < MIN_PRICES) {
            return null;
        }
        List<BigDecimal> sorted = prices.stream().sorted().toList();
        int index = (int) Math.ceil(0.75 * sorted.size()) - 1;
        return sorted.get(Math.max(0, index)).setScale(2, RoundingMode.HALF_UP);
    }

    /** 1–4 aus einem Betrag in Euro. */
    public static int of(BigDecimal eur) {
        if (eur.compareTo(BigDecimal.valueOf(12)) <= 0) {
            return 1;
        }
        if (eur.compareTo(BigDecimal.valueOf(25)) <= 0) {
            return 2;
        }
        return eur.compareTo(BigDecimal.valueOf(45)) <= 0 ? 3 : 4;
    }
}
