package com.dmnkels.vacationplanner.integrations.bookings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Zeilen aus der Wortliste von Tesseract. Tesseract zerlegt Tabellen in Spalten und liest erst alle Daten, dann alle Orte.
 * Hier zählt, was auf gleicher Höhe steht: „Mi., 9. Juni | Palermo | Abfahrt 18:00“ bleibt eine Zeile.
 */
final class ScanRows {

    private ScanRows() {
    }

    private static final class Line {
        int left = Integer.MAX_VALUE;
        int right;
        int top = Integer.MAX_VALUE;
        int bottom;
        final StringBuilder text = new StringBuilder();

        void add(int l, int t, int w, int h, String word) {
            left = Math.min(left, l);
            right = Math.max(right, l + w);
            top = Math.min(top, t);
            bottom = Math.max(bottom, t + h);
            text.append(text.isEmpty() ? "" : " ").append(word);
        }

        /** Gleiche Höhe: Die Zeilen überlappen sich senkrecht deutlich und stehen nebeneinander. */
        boolean beside(Line o) {
            int overlap = Math.min(bottom, o.bottom) - Math.max(top, o.top);
            return overlap > 0.6 * Math.min(bottom - top, o.bottom - o.top) && (right <= o.left || o.right <= left);
        }
    }

    /** @param tsv Ausgabe von {@code tesseract … tsv}: je Wort Block, Absatz, Zeile, Lage, Sicherheit und Text */
    static String of(String tsv) {
        if (!tsv.startsWith("level\t")) {
            return tsv; // keine Wortliste, sondern schon Text
        }
        List<Line> lines = new ArrayList<>();
        String current = "";
        for (String row : tsv.split("\\R")) {
            String[] c = row.split("\t", -1);
            if (c.length < 12 || !"5".equals(c[0]) || c[11].isBlank()) {
                continue;
            }
            String key = c[1] + "/" + c[2] + "/" + c[3] + "/" + c[4];
            if (!key.equals(current)) {
                lines.add(new Line());
                current = key;
            }
            lines.getLast().add(Integer.parseInt(c[6]), Integer.parseInt(c[7]), Integer.parseInt(c[8]), Integer.parseInt(c[9]), c[11].strip());
        }
        List<List<Line>> rows = new ArrayList<>();
        lines.sort(Comparator.comparingInt(l -> l.top));
        for (Line line : lines) {
            rows.stream().filter(r -> r.stream().allMatch(line::beside)).findFirst()
                    .orElseGet(() -> {
                        rows.add(new ArrayList<>());
                        return rows.getLast();
                    }).add(line);
        }
        StringBuilder out = new StringBuilder();
        for (List<Line> row : rows) {
            row.sort(Comparator.comparingInt(l -> l.left));
            out.append(String.join("  ", row.stream().map(l -> l.text.toString()).toList())).append('\n');
        }
        return out.toString();
    }
}
