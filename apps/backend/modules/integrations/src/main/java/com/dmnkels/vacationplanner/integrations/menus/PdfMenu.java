package com.dmnkels.vacationplanner.integrations.menus;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Speisekarten-PDF als Text, Spalte für Spalte (#116). Ein PDF kennt keine Zeilen, nur Textstücke mit Koordinaten: Der
 * Preis rechts vom Namen gehört dazu, das Gericht in der Nachbarspalte nicht.
 */
final class PdfMenu extends PDFTextStripper {

    /** Ein Textstück ohne große Lücke, von {@code start} bis {@code end} auf der Seite. */
    private record Piece(int row, float start, float end, String text) {

        boolean priced() {
            return !MenuPrices.all(text).isEmpty();
        }

        boolean named() {
            return MenuPrices.named(text);
        }

        Piece with(Piece next) {
            return new Piece(row, start, next.end(), text + " " + next.text());
        }
    }

    private static final int MAX_PAGES = 10;
    /** Lücke in Schriftgrößen, ab der etwas Neues beginnt; wechselt dabei die Schrift, genügt die kleinere. */
    private static final float GAP = 1.5f;
    private static final float FONT_GAP = 0.6f;
    /** „E N T R A N T E S“: gesperrt gesetzt. */
    private static final Pattern SPACED = Pattern.compile("(?<!\\S)\\S(?: \\S){2,}(?!\\S)");
    private static final Pattern SPACED_ANY = Pattern.compile("(?<!\\S)\\S(?: \\S)+(?!\\S)");

    private final List<List<Piece>> pages = new ArrayList<>();
    private int row;
    private TextPosition previous;

    private PdfMenu() {
        setSortByPosition(true);
        setEndPage(MAX_PAGES);
    }

    /** {@code symbol}: Währung für Karten, die nur Zahlen nennen; {@code null}, wenn unbekannt. */
    static String text(byte[] file, String symbol) throws IOException {
        PdfMenu menu = new PdfMenu();
        try (PDDocument document = Loader.loadPDF(file)) {
            menu.getText(document);
        }
        boolean plain = symbol != null && menu.count(Piece::priced) < PriceLevel.MIN_PRICES
                && menu.count(p -> MenuPrices.PLAIN.matcher(p.text()).find()) >= MenuPrices.MIN_PLAIN;
        StringBuilder text = new StringBuilder().append(MenuPrices.PDF);
        for (List<Piece> page : menu.pages) {
            List<Piece> pieces = page.stream().map(p -> new Piece(p.row(), p.start(), p.end(), readable(p.text()))).filter(p -> !p.text().isEmpty())
                    .map(p -> plain && MenuPrices.PLAIN.matcher(p.text()).find() ? new Piece(p.row(), p.start(), p.end(), p.text() + " " + symbol) : p).toList();
            columns(dishes(pieces)).forEach(p -> text.append(p.text()).append('\n'));
        }
        return text.toString();
    }

    private long count(java.util.function.Predicate<Piece> kind) {
        return pages.stream().flatMap(List::stream).filter(kind).count();
    }

    private static String readable(String text) {
        // „P O L L O  A S A D O“: zwei Leerzeichen trennen dann Wörter
        String t = SPACED.matcher(text).find() ? SPACED_ANY.matcher(text).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(m.group().replace(" ", ""))) : text;
        return t.replaceAll("[\\s\\p{Z}]+", " ").trim();
    }

    /** Je Zeile den Namen mit seinem Preis verbinden, egal ob der rechts oder links davon steht. */
    private static List<Piece> dishes(List<Piece> pieces) {
        List<Piece> result = new ArrayList<>();
        for (int i = 0; i < pieces.size(); ) {
            int end = i;
            while (end < pieces.size() && pieces.get(end).row() == pieces.get(i).row()) {
                end++;
            }
            boolean priceFirst = !pieces.get(i).named() && pieces.get(end - 1).named();
            for (; i < end; i++) {
                Piece piece = pieces.get(i);
                Piece next = i + 1 < end ? pieces.get(i + 1) : null;
                boolean pair = next != null && (priceFirst ? !piece.named() && piece.priced() && next.named() && !next.priced()
                        : piece.named() && !piece.priced() && !next.named() && next.priced());
                result.add(pair ? piece.with(next) : piece);
                i += pair ? 1 : 0;
            }
        }
        return result;
    }

    /** Spalten nacheinander statt nebeneinander: Eine Grenze überquert kaum eine Zeile, und auf beiden Seiten stehen Preise. */
    private static List<Piece> columns(List<Piece> pieces) {
        float border = 0;
        long fewest = pieces.size() / 10 + 1;
        for (Piece candidate : pieces) {
            float x = candidate.start() - 1;
            long crossing = pieces.stream().filter(p -> p.start() < x && p.end() > x).count();
            if (crossing < fewest && pieces.stream().filter(p -> p.start() < x && p.priced()).count() >= 3
                    && pieces.stream().filter(p -> p.start() >= x && p.priced()).count() >= 3) {
                fewest = crossing;
                border = x;
            }
        }
        if (border == 0) {
            return pieces;
        }
        float x = border;
        List<Piece> result = new ArrayList<>(columns(pieces.stream().filter(p -> p.start() < x).toList()));
        result.addAll(columns(pieces.stream().filter(p -> p.start() >= x).toList()));
        return result;
    }

    @Override
    protected void startPage(PDPage page) {
        pages.add(new ArrayList<>());
        row++;
    }

    @Override
    protected void writeLineSeparator() {
        row++;
    }

    /** Ein Stück kann zwei Spalten enthalten, wenn das PDF dazwischen ein Leerzeichen setzt: an großen Lücken teilen. */
    @Override
    protected void writeString(String text, List<TextPosition> positions) {
        int from = 0;
        for (int i = 1; i < positions.size(); i++) {
            if (apart(positions.get(i - 1), positions.get(i))) {
                add(joined(positions.subList(from, i)), positions.subList(from, i));
                from = i;
            }
        }
        add(from == 0 ? text : joined(positions.subList(from, positions.size())), positions.subList(from, positions.size()));
    }

    private static String joined(List<TextPosition> positions) {
        return positions.stream().map(TextPosition::getUnicode).collect(java.util.stream.Collectors.joining());
    }

    private void add(String text, List<TextPosition> positions) {
        TextPosition first = positions.get(0);
        TextPosition last = positions.get(positions.size() - 1);
        List<Piece> page = pages.get(pages.size() - 1);
        Piece before = page.isEmpty() ? null : page.get(page.size() - 1);
        Piece piece = new Piece(row, first.getXDirAdj(), last.getXDirAdj() + last.getWidthDirAdj(), text);
        if (before != null && before.row() == row && !apart(previous, first)) {
            page.set(page.size() - 1, before.with(piece));
        } else {
            page.add(piece);
        }
        previous = last;
    }

    private static boolean apart(TextPosition left, TextPosition right) {
        boolean sameFont = left.getFontSizeInPt() == right.getFontSizeInPt() && left.getFont().equals(right.getFont());
        return right.getXDirAdj() - left.getXDirAdj() - left.getWidthDirAdj() > (sameFont ? GAP : FONT_GAP) * right.getFontSizeInPt();
    }
}
