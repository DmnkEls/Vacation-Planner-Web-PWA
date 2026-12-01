package com.dmnkels.vacationplanner.leave.domain;

import com.dmnkels.vacationplanner.common.domain.Holiday;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntUnaryOperator;

/**
 * Sucht die besten freien Blöcke (#33): zusammenhängende Zeiträume, die mit einer gegebenen Zahl von Urlaubstagen
 * die meiste zusammenhängende Freizeit ergeben. Wochenenden der Arbeitswoche und Feiertage der Region zählen mit,
 * Sperrtage und bereits verplante Tage bleiben außen vor, ein Block über den Jahreswechsel kostet Urlaubstage aus
 * beiden Jahren. Reine Berechnung ohne Spring und ohne Persistenz.
 *
 * <p>Ordnung der Rangliste: die meisten freien Tage, dann die wenigsten Urlaubstage, dann die meisten genutzten
 * Feiertage, dann der früheste Beginn. Ein Brückentag ist ein Urlaubstag direkt neben einem Feiertag im Block.
 */
public final class LeaveBlockRecommender {

    /** So viele Alternativen enthält die Rangliste höchstens. */
    public static final int MAX_ALTERNATIVES = 8;
    /** Mehr Blöcke auf einmal sind kein Planungshorizont mehr. */
    public static final int MAX_BLOCKS = 4;

    private static final int POOL_SIZE = 64;
    private static final long SCORE_BASE = 4096;
    /** Markiert unerreichbare Zustände der Planungssuche. */
    private static final long IMPOSSIBLE = Long.MIN_VALUE / 2;

    /** Ein vorgeschlagener Block. */
    public record Proposal(LocalDate startDate, LocalDate endDate, int leaveDays, int freeDays, int holidaysUsed,
                           List<LocalDate> bridgeDays, List<Holiday> holidays,
                           Map<Integer, Integer> leaveDaysByYear) {

        public Proposal {
            bridgeDays = List.copyOf(bridgeDays);
            holidays = List.copyOf(holidays);
            // Aufsteigend nach Jahr und unveränderlich – die Reihenfolge bleibt auch in der Antwort erhalten.
            leaveDaysByYear = Collections.unmodifiableSortedMap(new TreeMap<>(leaveDaysByYear));
        }

        /** Freie Tage je Urlaubstag, auf zwei Nachkommastellen gerundet (9 Tage für 5 Urlaubstage = 1,80). */
        public BigDecimal freeDaysPerLeaveDay() {
            return BigDecimal.valueOf(freeDays).divide(BigDecimal.valueOf(leaveDays), 2, RoundingMode.HALF_UP);
        }
    }

    /** Ein Block als Halboffen-Intervall [from, to) über den Tagen des Kalenders. */
    private record Block(int from, int to, int leaveDays, int holidaysUsed, int holidayCount) {
        int freeDays() {
            return to - from;
        }
    }

    private static final Comparator<Block> BEST_FIRST = Comparator
            .comparingInt(Block::freeDays).reversed()
            .thenComparingInt(Block::leaveDays)
            .thenComparing(Comparator.comparingInt(Block::holidaysUsed).reversed())
            // Bei gleichem Preis gewinnen Blöcke mit mehr Feiertagen überhaupt (Weihnachten vor einem normalen Monat).
            .thenComparing(Comparator.comparingInt(Block::holidayCount).reversed())
            .thenComparingInt(Block::from);

    private static final Comparator<Block> WORST_FIRST = BEST_FIRST.reversed();

    /**
     * Rangliste einzelner Blöcke, die höchstens {@code maxLeaveDays} Urlaubstage kosten und je Jahr nicht mehr,
     * als dort noch frei ist ({@code remainingByYear}). Die Alternativen überlappen einander nicht.
     */
    public List<Proposal> rank(DayCalendar calendar, int maxLeaveDays, IntUnaryOperator remainingByYear) {
        Model model = new Model(calendar);
        PriorityQueue<Block> pool = new PriorityQueue<>(WORST_FIRST);
        for (int a = 0; a < model.n; a++) {
            if (!model.available[a]) {
                continue;
            }
            for (int b = a; b < model.n; b++) {
                if (!model.available[b]) {
                    break;
                }
                int total = model.totalCost(a, b + 1, maxLeaveDays, remainingByYear);
                if (total < 0) {
                    break; // Die Kosten wachsen nur – ein längerer Block passt erst recht nicht.
                }
                if (total == 0) {
                    continue; // Ohne Urlaubstag ist es kein Block.
                }
                pool.add(model.block(a, b + 1, total));
                if (pool.size() > POOL_SIZE) {
                    pool.poll();
                }
            }
        }
        List<Block> sorted = new ArrayList<>(pool);
        sorted.sort(BEST_FIRST);
        List<Block> chosen = new ArrayList<>();
        for (Block block : sorted) {
            if (chosen.size() == MAX_ALTERNATIVES) {
                break;
            }
            if (chosen.stream().noneMatch(c -> block.from() < c.to() && c.from() < block.to())) {
                chosen.add(block);
            }
        }
        return model.proposals(chosen);
    }

    /**
     * Der beste Plan aus bis zu {@code blocks} Blöcken, die zusammen höchstens {@code maxLeaveDays} Urlaubstage
     * kosten und je Jahr das Restkontingent ({@code remainingByYear}) nicht überschreiten – nach Beginn sortiert.
     * Gewertet wird die Summe der freien Tage, bei Gleichstand die Summe der Urlaubstage (weniger ist besser),
     * bei weiterem Gleichstand der früheste Beginn.
     *
     * <p>Die Suche ist eine dynamische Programmierung über (Blockzahl, Kalenderende, verbrauchte Urlaubstage):
     * Jeder Block wird gegen das Restbudget des Zustands geprüft, den er anschließt – zwei Blöcke kosten also
     * zusammen nie mehr als bestellt.
     */
    public List<Proposal> plan(DayCalendar calendar, int maxLeaveDays, int blocks, IntUnaryOperator remainingByYear) {
        Model model = new Model(calendar);
        int n = model.n;
        int k = Math.min(Math.max(1, blocks), MAX_BLOCKS);
        int budget = Math.min(maxLeaveDays, model.maxTotal(remainingByYear));
        if (n == 0 || budget <= 0) {
            return List.of();
        }
        // best[j][end][used]: bester Score mit höchstens j Blöcken bis Kalenderindex end und genau used Urlaubstagen.
        long[][][] best = new long[k + 1][n + 1][budget + 1];
        int[][][] choice = new int[k + 1][n + 1][budget + 1];
        for (int j = 0; j <= k; j++) {
            for (int end = 0; end <= n; end++) {
                Arrays.fill(best[j][end], IMPOSSIBLE);
                Arrays.fill(choice[j][end], -1);
            }
            best[j][0][0] = 0;
        }
        for (int j = 1; j <= k; j++) {
            for (int end = 1; end <= n; end++) {
                long[] row = best[j][end];
                long[] carried = best[j][end - 1];
                System.arraycopy(carried, 0, row, 0, budget + 1);
                for (int a = end - 1; a >= 0; a--) {
                    if (!model.available[a]) {
                        break;
                    }
                    int costs = model.totalCost(a, end, maxLeaveDays, remainingByYear);
                    if (costs < 0) {
                        break; // Der Block wird nach links nur länger – erst recht zu teuer.
                    }
                    if (costs == 0) {
                        continue; // Ohne Urlaubstag ist es kein Block.
                    }
                    long[] before = best[j - 1][a];
                    long gain = (long) (end - a) * SCORE_BASE - costs;
                    for (int used = costs; used <= budget; used++) {
                        long previous = before[used - costs];
                        if (previous == IMPOSSIBLE) {
                            continue;
                        }
                        long score = previous + gain;
                        if (score > row[used]) {
                            row[used] = score;
                            choice[j][end][used] = a;
                        }
                    }
                }
            }
        }
        int usedBlocks = 0;
        int usedDays = 0;
        long bestScore = 0;
        for (int j = 1; j <= k; j++) {
            for (int used = 0; used <= budget; used++) {
                if (best[j][n][used] > bestScore) {
                    bestScore = best[j][n][used];
                    usedBlocks = j;
                    usedDays = used;
                }
            }
        }
        if (usedBlocks == 0) {
            return List.of();
        }
        List<Block> found = new ArrayList<>();
        int end = n;
        for (int j = usedBlocks; j >= 1 && end > 0; ) {
            int a = choice[j][end][usedDays];
            if (a < 0) {
                end--;
                continue;
            }
            Block block = model.block(a, end, model.totalCost(a, end, maxLeaveDays, remainingByYear));
            if (block == null) {
                break;
            }
            found.add(block);
            usedDays -= block.leaveDays();
            end = a;
            j--;
        }
        Collections.reverse(found);
        return model.proposals(found);
    }


    /** Vorberechnete Indizes über den Kalender: je Tag verfügbar, Jahr, Urlaubstag nötig, Feiertag genutzt. */
    private static final class Model {

        private final DayCalendar.Day[] days;
        private final int n;
        private final boolean[] available;
        private final int[] yearOf;
        private final int[] years;
        private final int[][] costPrefix;
        private final int[] holidayPrefix;
        private final int[] holidayTotalPrefix;

        Model(DayCalendar calendar) {
            days = calendar.days().toArray(new DayCalendar.Day[0]);
            n = days.length;
            available = new boolean[n];
            yearOf = new int[n];
            TreeSet<Integer> distinct = new TreeSet<>();
            for (DayCalendar.Day day : days) {
                distinct.add(day.year());
            }
            years = distinct.stream().mapToInt(Integer::intValue).toArray();
            costPrefix = new int[years.length][n + 1];
            holidayPrefix = new int[n + 1];
            holidayTotalPrefix = new int[n + 1];
            List<Integer> yearList = new ArrayList<>(distinct);
            for (int i = 0; i < n; i++) {
                DayCalendar.Day day = days[i];
                available[i] = day.isAvailable();
                yearOf[i] = yearList.indexOf(day.year());
                for (int y = 0; y < years.length; y++) {
                    costPrefix[y][i + 1] = costPrefix[y][i] + (day.needsLeave() && y == yearOf[i] ? 1 : 0);
                }
                holidayPrefix[i + 1] = holidayPrefix[i] + (day.holidaySavesLeave() ? 1 : 0);
                holidayTotalPrefix[i + 1] = holidayTotalPrefix[i] + (day.holiday() != null ? 1 : 0);
            }
        }

        int holidaysUsed(int from, int to) {
            return holidayPrefix[to] - holidayPrefix[from];
        }

        int holidayCount(int from, int to) {
            return holidayTotalPrefix[to] - holidayTotalPrefix[from];
        }

        /** Kosten des Blocks [from, to) je Jahr – oder null, wenn ein Jahr sein Restkontingent oder das Gesamtbudget übersteigt. */
        int[] costs(int from, int to, int maxLeaveDays, IntUnaryOperator remainingByYear) {
            int[] costs = new int[years.length];
            int total = 0;
            for (int y = 0; y < years.length; y++) {
                costs[y] = costPrefix[y][to] - costPrefix[y][from];
                if (costs[y] > remainingByYear.applyAsInt(years[y])) {
                    return null;
                }
                total += costs[y];
            }
            return total > maxLeaveDays ? null : costs;
        }

        /** Urlaubstage des Blocks [from, to) insgesamt, oder -1, wenn er nicht in Budget und Restkontingente passt. */
        int totalCost(int from, int to, int maxLeaveDays, IntUnaryOperator remainingByYear) {
            int[] costs = costs(from, to, maxLeaveDays, remainingByYear);
            if (costs == null) {
                return -1;
            }
            int total = 0;
            for (int cost : costs) {
                total += cost;
            }
            return total;
        }

        /** So viele Urlaubstage stehen über alle Jahre des Kalenders höchstens zur Verfügung. */
        int maxTotal(IntUnaryOperator remainingByYear) {
            int total = 0;
            for (int year : years) {
                total += Math.max(0, remainingByYear.applyAsInt(year));
            }
            return total;
        }

        Block block(int from, int to, int leaveDays) {
            return leaveDays == 0 ? null
                    : new Block(from, to, leaveDays, holidaysUsed(from, to), holidayCount(from, to));
        }

        Proposal proposal(Block block) {
            List<LocalDate> bridges = new ArrayList<>();
            List<Holiday> holidays = new ArrayList<>();
            Map<Integer, Integer> byYear = new TreeMap<>();
            for (int i = block.from(); i < block.to(); i++) {
                DayCalendar.Day day = days[i];
                if (day.holiday() != null) {
                    holidays.add(new Holiday(day.date(), day.holiday()));
                }
                if (day.needsLeave()) {
                    byYear.merge(day.year(), 1, Integer::sum);
                    // Brückentag = Urlaubstag direkt neben einem Feiertag, der selbst auf einen Arbeitstag fällt
                    // (ein Sonntagsfeiertag macht keinen Montag zum Brückentag).
                    boolean beforeHoliday = i > block.from() && days[i - 1].holidaySavesLeave();
                    boolean afterHoliday = i + 1 < block.to() && days[i + 1].holidaySavesLeave();
                    if (beforeHoliday || afterHoliday) {
                        bridges.add(day.date());
                    }
                }
            }
            return new Proposal(days[block.from()].date(), days[block.to() - 1].date(), block.leaveDays(),
                    block.freeDays(), block.holidaysUsed(), bridges, holidays, byYear);
        }

        List<Proposal> proposals(List<Block> blocks) {
            List<Proposal> result = new ArrayList<>();
            for (Block block : blocks) {
                result.add(proposal(block));
            }
            return List.copyOf(result);
        }
    }
}
