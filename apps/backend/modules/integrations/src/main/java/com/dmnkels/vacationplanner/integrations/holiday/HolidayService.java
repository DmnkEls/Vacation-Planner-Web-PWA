package com.dmnkels.vacationplanner.integrations.holiday;

import de.focus_shift.jollyday.core.Holiday;
import de.focus_shift.jollyday.core.HolidayCalendar;
import de.focus_shift.jollyday.core.HolidayManager;
import de.focus_shift.jollyday.core.ManagerParameters;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Gesetzliche Feiertage in Deutschland, wahlweise mit denen eines Bundeslands (#17).
 *
 * <p>Feiertage kommen als Bibliothek (Jollyday, Apache 2.0 – ADR-0015) statt aus einem externen
 * Dienst: keine Netzwerkabhängigkeit, keine Ratenlimits, offline verfügbar. Je Bundesland und Jahr
 * werden sie einmal berechnet und dann aus dem Cache geliefert; ist der Dienst trotzdem nicht
 * nutzbar, bleibt der Kalender ohne Feiertage verwendbar (das Frontend blendet sie dann nur aus).
 */
@Service
public class HolidayService {

    /** Bundesländer in der Schreibweise von Jollyday (ISO 3166-2:DE, klein geschrieben). */
    public static final Set<String> SUBDIVISIONS = Set.of(
            "bw", "by", "be", "bb", "hb", "hh", "he", "mv", "ni", "nw", "rp", "sl", "sn", "st", "sh", "th");

    /** Mehr als gut ein Jahr auf einmal fragt niemand ab; schützt vor versehentlichen Riesenabfragen. */
    static final int MAX_RANGE_DAYS = 400;

    private final HolidayManager manager =
            HolidayManager.getInstance(ManagerParameters.create(HolidayCalendar.GERMANY));
    private final ConcurrentMap<String, List<Holiday>> cache = new ConcurrentHashMap<>();

    /**
     * Feiertage im Zeitraum, aufsteigend nach Datum. Ohne Bundesland nur die bundesweiten.
     *
     * @throws IllegalArgumentException bei ungültigem Zeitraum oder unbekanntem Bundesland
     */
    public List<Holiday> holidays(LocalDate from, LocalDate to, String subdivision) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("Von- und Bis-Datum werden benötigt.");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Das Bis-Datum darf nicht vor dem Von-Datum liegen.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("Zeiträume von mehr als " + MAX_RANGE_DAYS + " Tagen werden nicht unterstützt.");
        }
        String sub = normalize(subdivision);
        List<Holiday> result = new ArrayList<>();
        for (int year = from.getYear(); year <= to.getYear(); year++) {
            for (Holiday holiday : yearHolidays(Year.of(year), sub)) {
                if (!holiday.getDate().isBefore(from) && !holiday.getDate().isAfter(to)) {
                    result.add(holiday);
                }
            }
        }
        return List.copyOf(result);
    }

    /** Leer oder „de“ = nur bundesweite Feiertage; sonst eines der 16 Bundesländer. */
    static String normalize(String subdivision) {
        if (subdivision == null || subdivision.isBlank() || subdivision.equalsIgnoreCase("de")) {
            return "";
        }
        String sub = subdivision.trim().toLowerCase(Locale.ROOT);
        if (!SUBDIVISIONS.contains(sub)) {
            throw new IllegalArgumentException("Unbekanntes Bundesland (z. B. nw, by, he) – gefunden: " + subdivision);
        }
        return sub;
    }

    private List<Holiday> yearHolidays(Year year, String sub) {
        String key = year + "|" + sub;
        List<Holiday> cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        // Serialisiert befüllen: der Manager von Jollyday füllt seinen Jahres-Cache nicht nebenläufig sicher.
        synchronized (this) {
            return cache.computeIfAbsent(key, k -> {
                Set<Holiday> holidays = sub.isEmpty()
                        ? manager.getHolidays(year)
                        : manager.getHolidays(year, sub);
                return holidays.stream()
                        .sorted(Comparator.comparing(Holiday::getDate)
                                .thenComparing(h -> h.getDescription(Locale.GERMANY)))
                        .toList();
            });
        }
    }

    /** Deutsche Bezeichnung des Feiertags (z. B. „Tag der Deutschen Einheit“). */
    public static String name(Holiday holiday) {
        return holiday.getDescription(Locale.GERMANY);
    }
}
