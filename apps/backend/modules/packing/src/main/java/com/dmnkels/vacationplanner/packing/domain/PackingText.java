package com.dmnkels.vacationplanner.packing.domain;

import java.util.Locale;
import java.util.Objects;

/** Textregeln für Packlisten und Vorlagen: leer verboten, höchstens 255 Zeichen; Gleichheit ohne Groß-/Kleinschreibung. */
public final class PackingText {

    public static final int MAX_LENGTH = 255;

    private PackingText() {
    }

    /** Getrimmt und in einer Zeile; wirft bei leerem oder zu langem Text (422 mit Nutzertext). */
    public static String clean(String text) {
        String value = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Der Eintrag darf nicht leer sein.");
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Der Eintrag darf höchstens " + MAX_LENGTH + " Zeichen lang sein.");
        }
        return value;
    }

    /** Vergleichsform für „gibt es schon“: ohne Groß-/Kleinschreibung und ohne überflüssige Leerzeichen. */
    public static String key(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static boolean same(String a, String b) {
        return Objects.equals(key(a), key(b));
    }
}
