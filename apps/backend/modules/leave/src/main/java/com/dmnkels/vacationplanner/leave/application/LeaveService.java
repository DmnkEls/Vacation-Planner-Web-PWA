package com.dmnkels.vacationplanner.leave.application;

import com.dmnkels.vacationplanner.common.domain.Holiday;
import com.dmnkels.vacationplanner.common.domain.Holidays;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.leave.domain.DayCalendar;
import com.dmnkels.vacationplanner.leave.domain.LeaveBlockRecommender;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntry;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntryRepository;
import com.dmnkels.vacationplanner.leave.domain.LeaveKind;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettings;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettingsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/**
 * Die Urlaubstage einer Person (#33). Kontingent, Arbeitswoche und Feiertagsregion gelten je Jahr; verplant sind
 * die Arbeitstage aller Reisen mit festem Zeitraum und die eigenen Urlaubstage. Alles liest und schreibt nur die
 * Person selbst – ihre Einträge sieht niemand sonst.
 */
@Service
public class LeaveService {

    private static final Logger log = LoggerFactory.getLogger(LeaveService.class);
    static final String NOTE_NO_SETTINGS = "Noch keine Einstellungen: gerechnet wird mit 30 Urlaubstagen, "
            + "Montag bis Freitag und bundesweiten Feiertagen.";
    static final String NOTE_NO_HOLIDAYS = "Feiertage sind gerade nicht verfügbar – gerechnet wurde nur mit Wochenenden.";

    private final LeaveSettingsRepository settings;
    private final LeaveEntryRepository entries;
    private final TripFacts trips;
    private final TripAccess access;
    private final Holidays holidays;
    private final Clock clock;
    private final LeaveBlockRecommender recommender = new LeaveBlockRecommender();

    public LeaveService(LeaveSettingsRepository settings, LeaveEntryRepository entries, TripFacts trips,
                        TripAccess access, Holidays holidays, Clock clock) {
        this.settings = settings;
        this.entries = entries;
        this.trips = trips;
        this.access = access;
        this.holidays = holidays;
        this.clock = clock;
    }

    /** Eine Reise mit festem Zeitraum, die in das Jahr fällt. */
    public record PlannedBlock(UUID tripId, String title, LocalDate startDate, LocalDate endDate, int leaveDays) {
    }

    /** Kontingent und verplante Tage des Jahres; {@code remaining} darf negativ sein (überplant). */
    public record Summary(int allowanceDays, int fromTrips, int ownEntries, int plannedTotal, int remaining) {
    }

    /** Alles, was die Jahresansicht zeigt. */
    public record YearOverview(int year, LeaveSettings settings, boolean settingsConfigured, List<PlannedBlock> trips,
                               List<LeaveEntry> entries, Summary summary, boolean holidaysAvailable, String note) {
    }

    /** Das Ergebnis der Empfehlung; {@code note} erklärt Einschränkungen (keine Feiertage, nichts frei). */
    public record Recommendation(int year, int daysRequested, int blocksRequested, boolean holidaysAvailable,
                                 String note, List<LeaveBlockRecommender.Proposal> proposals) {
    }

    /** Urlaubstage eines möglichen Zeitraums einer Reise (#17). */
    public record PeriodCost(UUID periodId, LocalDate startDate, LocalDate endDate, int leaveDays, boolean preferred,
                             boolean cheapest) {
    }

    /** Was eine Reise an Urlaubstagen kostet: je möglichem Zeitraum und – wenn vorhanden – für den festen Zeitraum. */
    public record TripLeaveCost(UUID tripId, String title, List<PeriodCost> periods, Integer fixedLeaveDays,
                                List<Integer> workingDays, String subdivision) {
    }

    @Transactional(readOnly = true)
    public YearOverview overview(UUID userId, int year) {
        checkYear(year);
        Optional<LeaveSettings> stored = settings.find(userId, year);
        LeaveSettings current = stored.orElseGet(() -> LeaveSettings.defaults(userId, year));
        Planned planned = plannedBlocks(userId, year, current);
        LocalDate jan1 = LocalDate.of(year, 1, 1);
        LocalDate dec31 = LocalDate.of(year, 12, 31);
        List<LeaveEntry> yearEntries = entries.findByUser(userId, jan1, dec31);
        int fromTrips = planned.blocks().stream().mapToInt(PlannedBlock::leaveDays).sum();
        int own = (int) yearEntries.stream().filter(e -> e.kind() == LeaveKind.LEAVE).count();
        int total = fromTrips + own;
        Summary summary = new Summary(current.allowanceDays(), fromTrips, own, total, current.allowanceDays() - total);
        return new YearOverview(year, current, stored.isPresent(), planned.blocks(), yearEntries, summary,
                planned.holidays().available(), note(stored.isPresent(), planned.holidays().available()));
    }

    @Transactional
    public LeaveSettings saveSettings(UUID userId, int year, Integer allowanceDays, List<Integer> workingDays,
                                      String subdivision) {
        checkYear(year);
        if (allowanceDays == null) {
            throw new IllegalArgumentException("allowanceDays fehlt.");
        }
        if (workingDays == null || workingDays.isEmpty()) {
            throw new IllegalArgumentException("workingDays fehlt: mindestens ein Wochentag (1 = Montag … 7 = Sonntag).");
        }
        Set<DayOfWeek> days;
        try {
            days = workingDays.stream().map(DayOfWeek::of)
                    .collect(java.util.stream.Collectors.toCollection(() -> EnumSet.noneOf(DayOfWeek.class)));
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("workingDays: Wochentage werden als 1 (Montag) bis 7 (Sonntag) angegeben.");
        }
        LeaveSettings saved = new LeaveSettings(userId, year, allowanceDays, days, subdivision);
        if (saved.subdivision() != null) {
            checkSubdivision(saved);
        }
        settings.save(saved);
        return saved;
    }

    @Transactional
    public LeaveEntry addEntry(UUID userId, LocalDate date, LeaveKind kind, String note) {
        if (date == null) {
            throw new IllegalArgumentException("date fehlt.");
        }
        checkYear(date.getYear());
        if (kind == null) {
            throw new IllegalArgumentException("kind fehlt: LEAVE oder BLOCKED.");
        }
        if (note != null && note.length() > 500) {
            throw new IllegalArgumentException("Der Hinweis darf höchstens 500 Zeichen lang sein.");
        }
        if (entries.find(userId, date).isPresent()) {
            throw new IllegalStateException("Für diesen Tag gibt es schon einen Eintrag.");
        }
        return entries.save(new LeaveEntry(UUID.randomUUID(), userId, date, kind, note));
    }

    @Transactional
    public void deleteEntry(UUID userId, UUID id) {
        if (!entries.delete(id, userId)) {
            throw new NotFoundException("Eintrag nicht gefunden: " + id);
        }
    }

    @Transactional(readOnly = true)
    public List<LeaveEntry> entries(UUID userId, int year) {
        checkYear(year);
        return entries.findByUser(userId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    /**
     * Empfehlung für das Jahr: {@code days} Urlaubstage (ohne Angabe: das Restkontingent) in {@code blocks}
     * Blöcken (ohne Angabe: einer). Liegt das Jahr in der Zukunft, beginnt der Horizont am 1. Januar, im laufenden
     * Jahr heute; er reicht bis zum Jahresende des Folgejahres, damit Blöcke über den Jahreswechsel dabei sind.
     */
    @Transactional(readOnly = true)
    public Recommendation recommend(UUID userId, int year, Integer days, Integer blocks) {
        checkYear(year);
        int blockCount = blocks == null ? 1 : blocks;
        if (blockCount < 1 || blockCount > LeaveBlockRecommender.MAX_BLOCKS) {
            throw new IllegalArgumentException("Blöcke: 1 bis " + LeaveBlockRecommender.MAX_BLOCKS + ".");
        }
        LeaveSettings current = settings.find(userId, year).orElseGet(() -> LeaveSettings.defaults(userId, year));
        LeaveSettings next = settings.find(userId, year + 1).orElseGet(() -> current.inYear(year + 1));
        Map<Integer, Integer> remaining = new HashMap<>();
        remaining.put(year, remainingIn(userId, year, current));
        remaining.put(year + 1, remainingIn(userId, year + 1, next));
        int maxDays = days == null ? Math.max(0, remaining.get(year)) : days;
        if (maxDays < 0) {
            throw new IllegalArgumentException("days darf nicht negativ sein.");
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate from = LocalDate.of(year, 1, 1);
        if (year == today.getYear() && today.isAfter(from)) {
            from = today;
        }
        LocalDate to = LocalDate.of(year + 1, 12, 31);
        if (from.isAfter(to) || maxDays == 0) {
            return new Recommendation(year, maxDays, blockCount, true, null, List.of());
        }
        HolidaySet holidaySet = holidaysOf(current, from, to);
        Set<LocalDate> blocked = new HashSet<>();
        Set<LocalDate> taken = new HashSet<>();
        for (LeaveEntry entry : entries.findByUser(userId, from, to)) {
            (entry.kind() == LeaveKind.BLOCKED ? blocked : taken).add(entry.date());
        }
        for (TripOutline trip : trips.fixedTripsOf(userId)) {
            for (LocalDate d = trip.fact().startDate(); !d.isAfter(trip.fact().endDate()); d = d.plusDays(1)) {
                if (!d.isBefore(from) && !d.isAfter(to)) {
                    taken.add(d);
                }
            }
        }
        IntFunction<LeaveSettings> byYear = y -> y == year ? current : next;
        DayCalendar calendar = DayCalendar.of(from, to, byYear, holidaySet.byDate(), blocked, taken);
        IntUnaryOperator remainingByYear = y -> remaining.getOrDefault(y, 0);
        List<LeaveBlockRecommender.Proposal> proposals = blockCount == 1
                ? recommender.rank(calendar, maxDays, remainingByYear)
                : recommender.plan(calendar, maxDays, blockCount, remainingByYear);
        String note = null;
        if (!holidaySet.available()) {
            note = NOTE_NO_HOLIDAYS;
        } else if (proposals.isEmpty()) {
            note = "Für " + maxDays + " Urlaubstage ist ab dem " + from + " kein zusammenhängender Block mehr frei.";
        }
        return new Recommendation(year, maxDays, blockCount, holidaySet.available(), note, proposals);
    }

    /** Urlaubstage je möglichem Zeitraum einer Reise (#17) und für den festen Zeitraum – für alle mit Blickrecht. */
    @Transactional(readOnly = true)
    public TripLeaveCost tripLeaveCost(UUID userId, UUID tripId) {
        access.requireView(tripId, userId);
        TripOutline outline = trips.outlineOf(tripId)
                .orElseThrow(() -> new NotFoundException("Trip nicht gefunden: " + tripId));
        int referenceYear = outline.hasFixedPeriod() ? outline.fact().startDate().getYear() : LocalDate.now(clock).getYear();
        LeaveSettings reference = settingsOf(userId, referenceYear);
        List<PeriodCost> costs = new ArrayList<>();
        for (TripOutline.PeriodOptionFact period : outline.periods()) {
            LeaveSettings periodSettings = settingsOf(userId, period.startDate().getYear());
            costs.add(new PeriodCost(period.id(), period.startDate(), period.endDate(),
                    leaveDaysOf(periodSettings, period.startDate(), period.endDate()), period.preferred(), false));
        }
        int cheapest = costs.stream().mapToInt(PeriodCost::leaveDays).min().orElse(-1);
        List<PeriodCost> marked = costs.stream()
                .map(c -> new PeriodCost(c.periodId(), c.startDate(), c.endDate(), c.leaveDays(), c.preferred(),
                        c.leaveDays() == cheapest))
                .toList();
        Integer fixed = outline.hasFixedPeriod()
                ? leaveDaysOf(reference, outline.fact().startDate(), outline.fact().endDate())
                : null;
        return new TripLeaveCost(tripId, outline.title(), marked, fixed, reference.workingDaysAsIsoNumbers(),
                reference.subdivision());
    }

    private int remainingIn(UUID userId, int year, LeaveSettings current) {
        int fromTrips = plannedBlocks(userId, year, current).blocks().stream().mapToInt(PlannedBlock::leaveDays).sum();
        int own = (int) entries.findByUser(userId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .filter(e -> e.kind() == LeaveKind.LEAVE).count();
        return current.allowanceDays() - fromTrips - own;
    }

    private LeaveSettings settingsOf(UUID userId, int year) {
        return settings.find(userId, year).orElseGet(() -> LeaveSettings.defaults(userId, year));
    }

    private int leaveDaysOf(LeaveSettings current, LocalDate from, LocalDate to) {
        HolidaySet holidaySet = holidaysOf(current, from, to);
        DayCalendar calendar = DayCalendar.of(from, to, y -> current.inYear(y), holidaySet.byDate(), Set.of(), Set.of());
        return (int) calendar.leaveDays(from, to);
    }

    /** Verplante Blöcke des Jahres: Arbeitstage aller Reisen mit festem Zeitraum, die das Jahr schneiden. */
    private Planned plannedBlocks(UUID userId, int year, LeaveSettings current) {
        LocalDate jan1 = LocalDate.of(year, 1, 1);
        LocalDate dec31 = LocalDate.of(year, 12, 31);
        List<TripOutline> overlapping = trips.fixedTripsOf(userId).stream()
                .filter(t -> !t.fact().endDate().isBefore(jan1) && !t.fact().startDate().isAfter(dec31))
                .toList();
        LocalDate from = jan1;
        LocalDate to = dec31;
        for (TripOutline trip : overlapping) {
            from = trip.fact().startDate().isBefore(from) ? trip.fact().startDate() : from;
            to = trip.fact().endDate().isAfter(to) ? trip.fact().endDate() : to;
        }
        HolidaySet holidaySet = holidaysOf(current, from, to);
        IntFunction<LeaveSettings> byYear = y -> settings.find(userId, y).orElseGet(() -> current.inYear(y));
        DayCalendar calendar = DayCalendar.of(from, to, byYear, holidaySet.byDate(), Set.of(), Set.of());
        List<PlannedBlock> blocks = new ArrayList<>();
        for (TripOutline trip : overlapping) {
            LocalDate start = trip.fact().startDate().isBefore(jan1) ? jan1 : trip.fact().startDate();
            LocalDate end = trip.fact().endDate().isAfter(dec31) ? dec31 : trip.fact().endDate();
            blocks.add(new PlannedBlock(trip.tripId(), trip.title(), trip.fact().startDate(), trip.fact().endDate(),
                    (int) calendar.leaveDays(start, end)));
        }
        return new Planned(List.copyOf(blocks), holidaySet);
    }

    private void checkSubdivision(LeaveSettings saved) {
        try {
            holidays.holidays(LocalDate.of(saved.year(), 1, 1), LocalDate.of(saved.year(), 1, 2), saved.subdivision());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unbekannte Feiertagsregion: " + saved.subdivision());
        }
    }

    private HolidaySet holidaysOf(LeaveSettings current, LocalDate from, LocalDate to) {
        try {
            Map<LocalDate, String> byDate = new HashMap<>();
            for (Holiday holiday : holidays.holidays(from, to, current.subdivision())) {
                byDate.putIfAbsent(holiday.date(), holiday.name());
            }
            return new HolidaySet(Map.copyOf(byDate), true);
        } catch (RuntimeException e) {
            log.warn("Feiertage von {} bis {} (Region {}) nicht verfügbar: {}", from, to, current.subdivision(),
                    e.toString());
            return new HolidaySet(Map.of(), false);
        }
    }

    private static String note(boolean configured, boolean holidaysAvailable) {
        List<String> parts = new ArrayList<>();
        if (!configured) {
            parts.add(NOTE_NO_SETTINGS);
        }
        if (!holidaysAvailable) {
            parts.add(NOTE_NO_HOLIDAYS);
        }
        return String.join(" ", parts).isEmpty() ? null : String.join(" ", parts);
    }

    private static void checkYear(int year) {
        if (year < LeaveSettings.MIN_YEAR || year > LeaveSettings.MAX_YEAR) {
            throw new IllegalArgumentException("Das Jahr muss zwischen " + LeaveSettings.MIN_YEAR + " und "
                    + LeaveSettings.MAX_YEAR + " liegen.");
        }
    }

    private record Planned(List<PlannedBlock> blocks, HolidaySet holidays) {
    }

    private record HolidaySet(Map<LocalDate, String> byDate, boolean available) {
    }
}
