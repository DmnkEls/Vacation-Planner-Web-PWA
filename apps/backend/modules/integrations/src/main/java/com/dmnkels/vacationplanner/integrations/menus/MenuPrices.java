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
 * Auf Karten stehen auch Mengen, Uhrzeiten und Telefonnummern. Steht der Preis allein in seiner Zeile, gehört der Name
 * aus den Zeilen davor dazu.
 */
public final class MenuPrices {

    /** Eine Zeile mit erkanntem Preis, möglichst mit dem Namen des Gerichts. */
    public record PriceLine(String line, BigDecimal amount, String currency) {
    }

    /** Ein Preis im Text, Ziffern und Währung von {@code start} bis {@code end}. */
    public record Price(BigDecimal amount, String currency, int start, int end) {
    }

    static final int MAX_LINES = 80;
    static final int MAX_NAME = 150;
    private static final Set<String> NO_DECIMALS = Set.of("JPY", "KRW", "VND", "IDR", "HUF", "CLP", "ISK", "TWD");
    private static final String NUMBER = "(\\d{1,3}(?:[.,  ]\\d{3})+|\\d+)(?:[.,](\\d{1,2}|-{1,2}))?";
    private static final String SYMBOL = "€|EUR|\\$|USD|US\\$|£|GBP|¥|￥|円|JPY|CHF|Fr\\.|SFr\\.|₩|KRW|฿|THB|Kč|CZK|zł|PLN|kr|SEK|NOK|DKK|₫|VND|Rp|IDR|R\\$|BRL|AED|MAD|TL|₺|TRY";
    private static final Pattern BEFORE = Pattern.compile("(?<![A-Za-z])(" + SYMBOL + ")\\s?" + NUMBER);
    private static final Pattern AFTER = Pattern.compile(NUMBER + "\\s?(" + SYMBOL + ")(?![A-Za-z])");

    /** Wörter neben einem Preis, die kein Gericht benennen: Größe, Steuer, „Preis“. */
    private static final Pattern NO_NAME = Pattern.compile("(?iU)\\b(preis|price|precio|prix|prezzo|prijs|preço|inkl|incl|mwst|iva|tva|"
            + "unidad|ud|person|persona|personne|pers|pro|per|por|par|je|ab|stück|klein|gro(?:ß|ss)|mittel|small|medium|large|from|desde)\\b|販売価格|宅配価格|価格|税込|税抜|税別");
    private static final Pattern ASIAN = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\p{IsThai}]");

    private MenuPrices() {
    }

    /**
     * Höchstens {@value #MAX_LINES} Zeilen, gleiche Zeilen nur einmal. Eine Zeile nur mit Preis bekommt die letzten beiden
     * Zeilen seit dem vorigen Preis davor. Fehlt dort ein Name (zweite Größe desselben Gerichts), bleibt sie ohne.
     */
    public static List<PriceLine> extract(String text) {
        List<PriceLine> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        List<String> before = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (line.isEmpty() || line.length() > 200) {
                continue;
            }
            PriceLine found = find(line);
            if (found == null) {
                if (named(line)) {
                    before.add(line);
                }
                continue;
            }
            if (!named(line) && !before.isEmpty()) {
                String name = String.join(" ", before.subList(Math.max(0, before.size() - 2), before.size()));
                found = new PriceLine(clip(name, MAX_NAME) + " " + line, found.amount(), found.currency());
            }
            before.clear();
            if (seen.add(found.line())) {
                result.add(found);
                if (result.size() >= MAX_LINES) {
                    break;
                }
            }
        }
        return result;
    }

    static PriceLine find(String line) {
        return all(line).stream().findFirst().map(p -> new PriceLine(line, p.amount(), p.currency())).orElse(null);
    }

    /**
     * Alle Preise einer Zeile. Ob die Währung davor oder dahinter steht, entscheidet die Schreibweise mit mehr Treffern:
     * „312,40 EUR 86,20 EUR“ sind zwei Preise mit der Währung dahinter, nicht „EUR 86,20“.
     */
    public static List<Price> all(String line) {
        List<Price> before = matches(BEFORE.matcher(line), 2, 3, 1);
        List<Price> after = matches(AFTER.matcher(line), 1, 2, 3);
        if (before.size() != after.size()) {
            return before.size() > after.size() ? before : after;
        }
        // „Pasta 14,50 € 2 Personen“: Der Betrag mit Nachkommastellen ist der Preis
        boolean cents = !after.isEmpty() && after.get(0).amount().scale() > 0 && before.get(0).amount().scale() == 0;
        return cents ? after : before;
    }

    private static List<Price> matches(Matcher m, int whole, int fraction, int symbol) {
        List<Price> result = new ArrayList<>();
        while (m.find()) {
            String currency = currency(m.group(symbol));
            BigDecimal amount = amount(m.group(whole), m.group(fraction), currency);
            if (amount != null) {
                result.add(new Price(amount, currency, m.start(), m.end()));
            }
        }
        return result;
    }

    /** Ob neben den Preisen noch etwas steht, das ein Gericht benennen kann. */
    static boolean named(String line) {
        StringBuilder rest = new StringBuilder(line);
        List<Price> prices = all(line);
        for (int i = prices.size() - 1; i >= 0; i--) {
            rest.replace(prices.get(i).start(), prices.get(i).end(), " ");
        }
        String words = NO_NAME.matcher(rest).replaceAll(" ");
        return words.codePoints().filter(Character::isLetter).count() >= 3 || ASIAN.matcher(words).results().count() >= 2;
    }

    /** Auf ganze Wörter gekürzt. */
    static String clip(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int space = text.lastIndexOf(' ', max);
        return text.substring(0, space > max / 2 ? space : max).trim() + "…";
    }

    private static BigDecimal amount(String whole, String fraction, String currency) {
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
            return amount.signum() > 0 ? amount : null;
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
