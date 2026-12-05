package com.dmnkels.vacationplanner.integrations.menus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Preise auf einer Speisekarte erkennen (#116, Stufe 1 ohne LLM): je Zeile ein Betrag mit Währungszeichen davor oder
 * dahinter – „Pasta 14,50 €“, „€ 9.90“, „ラーメン ¥980“, „980円“, „CHF 18.50“, „$12“. Zahlen ohne Währung zählen nicht:
 * Auf Karten stehen auch Mengen, Uhrzeiten und Telefonnummern.
 */
public final class MenuPrices {

    /** Eine Zeile mit erkanntem Preis. */
    public record PriceLine(String line, BigDecimal amount, String currency) {
    }

    static final int MAX_LINES = 80;
    private static final Set<String> NO_DECIMALS = Set.of("JPY", "KRW", "VND", "IDR", "HUF", "CLP", "ISK", "TWD");
    private static final String NUMBER = "(\\d{1,3}(?:[.,  ]\\d{3})+|\\d+)(?:[.,](\\d{1,2}|-{1,2}))?";
    private static final String SYMBOL = "€|EUR|\\$|USD|US\\$|£|GBP|¥|￥|円|JPY|CHF|Fr\\.|SFr\\.|₩|KRW|฿|THB|Kč|CZK|zł|PLN|kr|SEK|NOK|DKK|₫|VND|Rp|IDR|R\\$|BRL|AED|MAD|TL|₺|TRY";
    private static final Pattern BEFORE = Pattern.compile("(?<![A-Za-z])(" + SYMBOL + ")\\s?" + NUMBER);
    private static final Pattern AFTER = Pattern.compile(NUMBER + "\\s?(" + SYMBOL + ")(?![A-Za-z])");

    private MenuPrices() {
    }

    /** Höchstens {@value #MAX_LINES} Zeilen, gleiche Zeilen nur einmal. */
    public static List<PriceLine> extract(String text) {
        List<PriceLine> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (line.isEmpty() || line.length() > 200 || !seen.add(line)) {
                continue;
            }
            PriceLine found = find(line);
            if (found != null) {
                result.add(found);
                if (result.size() >= MAX_LINES) {
                    break;
                }
            }
        }
        return result;
    }

    static PriceLine find(String line) {
        Matcher before = BEFORE.matcher(line);
        if (before.find()) {
            return line(line, before.group(2), before.group(3), currency(before.group(1)));
        }
        Matcher after = AFTER.matcher(line);
        if (after.find()) {
            return line(line, after.group(1), after.group(2), currency(after.group(3)));
        }
        return null;
    }

    private static PriceLine line(String line, String whole, String fraction, String currency) {
        if (currency == null) {
            return null;
        }
        String digits;
        if (NO_DECIMALS.contains(currency)) {
            digits = whole.replaceAll("[.,  ]", "");
        } else {
            digits = whole.replaceAll("[.,  ](?=\\d{3}(\\D|$))", "");
            if (fraction != null && fraction.matches("\\d{1,2}")) {
                digits += "." + (fraction.length() == 1 ? fraction + "0" : fraction);
            }
        }
        try {
            BigDecimal amount = new BigDecimal(digits);
            return amount.signum() > 0 ? new PriceLine(line, amount, currency) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String currency(String symbol) {
        return switch (symbol.toUpperCase(Locale.ROOT)) {
            case "€", "EUR" -> "EUR";
            case "$", "USD", "US$" -> "USD";
            case "£", "GBP" -> "GBP";
            case "¥", "￥", "円", "JPY" -> "JPY";
            case "CHF", "FR.", "SFR." -> "CHF";
            case "₩", "KRW" -> "KRW";
            case "฿", "THB" -> "THB";
            case "KČ", "CZK" -> "CZK";
            case "ZŁ", "PLN" -> "PLN";
            case "SEK" -> "SEK";
            case "NOK" -> "NOK";
            case "DKK" -> "DKK";
            case "₫", "VND" -> "VND";
            case "RP", "IDR" -> "IDR";
            case "R$", "BRL" -> "BRL";
            case "AED" -> "AED";
            case "MAD" -> "MAD";
            case "TL", "₺", "TRY" -> "TRY";
            default -> null; // „kr“ ist mehrdeutig (SEK, NOK, DKK, ISK) – lieber kein Preis als ein falscher
        };
    }

    /** Die häufigste Währung der Zeilen; Zeilen in anderen Währungen fallen bei der Kategorie weg. */
    public static String mainCurrency(List<PriceLine> lines) {
        return lines.stream()
                .collect(java.util.stream.Collectors.groupingBy(PriceLine::currency, java.util.stream.Collectors.counting()))
                .entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(null);
    }
}
