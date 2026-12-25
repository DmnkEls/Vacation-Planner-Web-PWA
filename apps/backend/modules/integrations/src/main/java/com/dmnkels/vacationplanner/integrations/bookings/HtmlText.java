package com.dmnkels.vacationplanner.integrations.bookings;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;

/**
 * HTML als Text mit Zeilen, wie man sie sieht: Jeder Absatz und jede Tabellenzeile wird eine Zeile, Beschriftung und Wert
 * stehen zusammen („Check-in 04.06.2027, 15:00“). Ohne das klebt alles aneinander oder jede Zelle steht für sich.
 */
final class HtmlText {

    private HtmlText() {
    }

    static String of(String html) {
        Document doc = Jsoup.parse(html);
        doc.select("script, style, head, noscript, template, [hidden], [style~=(?i)display\\s*:\\s*none]").remove();
        StringBuilder out = new StringBuilder();
        NodeTraversor.traverse(new NodeVisitor() {
            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode t) {
                    append(out, t.text());
                } else if (node instanceof Element e) {
                    if (cell(e)) {
                        append(out, " ");
                    } else if (e.isBlock() || "br".equals(e.normalName())) {
                        newLine(out);
                    }
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (node instanceof Element e && e.isBlock() && !cell(e)) {
                    newLine(out);
                }
            }
        }, doc.body());
        return out.toString().strip();
    }

    /** Eine Zelle in einer echten Tabellenzeile. Tabellen, die nur dem Layout dienen, enthalten weitere Tabellen oder Absätze. */
    private static boolean cell(Element e) {
        Element row = e.closest("tr");
        return row != null && e != row && row.selectFirst("table, p + p, div + div, li + li") == null;
    }

    private static void append(StringBuilder out, String text) {
        boolean spaced = out.isEmpty() || Character.isWhitespace(out.charAt(out.length() - 1));
        out.append(spaced ? text.stripLeading() : text);
    }

    private static void newLine(StringBuilder out) {
        while (!out.isEmpty() && out.charAt(out.length() - 1) == ' ') {
            out.setLength(out.length() - 1);
        }
        if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
    }
}
