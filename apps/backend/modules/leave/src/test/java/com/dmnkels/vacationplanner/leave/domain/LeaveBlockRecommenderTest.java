package com.dmnkels.vacationplanner.leave.domain;

import com.dmnkels.vacationplanner.common.domain.Holiday;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Die Rechenbeispiele aus Issue #33 für NRW 2027 und die Regeln über den Jahreswechsel. Die Feiertage stehen fest
 * im Test, damit nichts geladen werden muss – der echte Feiertagsdienst ist in LeaveFlowIT im Spiel.
 */
class LeaveBlockRecommenderTest {

    private static final UUID USER = UUID.randomUUID();
    private static final LeaveSettings NRW = new LeaveSettings(USER, 2027, 30, EnumSet.range(MONDAY, FRIDAY), "nw");

    /**
     * Feiertage in NRW 2027/2028 (Januar), wie der Feiertagsdienst sie liefert. Heilige Drei Könige gibt es dort
     * nicht (nur in Baden-Württemberg, Bayern und Sachsen-Anhalt), Fronleichnam und Allerheiligen nur dort.
     */
    private static final Map<LocalDate, String> NRW_HOLIDAYS = Map.ofEntries(
            entry(LocalDate.of(2027, 1, 1), "Neujahr"),
            entry(LocalDate.of(2027, 3, 26), "Karfreitag"),
            entry(LocalDate.of(2027, 3, 29), "Ostermontag"),
            entry(LocalDate.of(2027, 5, 1), "Tag der Arbeit"),
            entry(LocalDate.of(2027, 5, 6), "Christi Himmelfahrt"),
            entry(LocalDate.of(2027, 5, 17), "Pfingstmontag"),
            entry(LocalDate.of(2027, 5, 27), "Fronleichnam"),
            entry(LocalDate.of(2027, 10, 3), "Tag der Deutschen Einheit"),
            entry(LocalDate.of(2027, 11, 1), "Allerheiligen"),
            entry(LocalDate.of(2027, 12, 25), "1. Weihnachtstag"),
            entry(LocalDate.of(2027, 12, 26), "2. Weihnachtstag"),
            entry(LocalDate.of(2028, 1, 1), "Neujahr"));

    private final LeaveBlockRecommender recommender = new LeaveBlockRecommender();

    private static DayCalendar calendar(Map<LocalDate, String> holidays, Set<LocalDate> blocked, Set<LocalDate> taken) {
        return DayCalendar.of(LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 31), y -> NRW.inYear(y), holidays,
                blocked, taken);
    }

    @Test
    void fuenfUrlaubstageUmDenJahreswechselErgebenNeunFreieTage() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                5, year -> 30);

        // Das Beispiel aus dem Issue: Sa 25.12.2027 bis Sa 2.1.2028 – der 2. Weihnachtstag und Neujahr liegen auf ein
        // Wochenende, kein Feiertag erspart einen Urlaubstag, und mit dem Wochenende danach sind es neun Tage frei.
        LeaveBlockRecommender.Proposal weihnachten = proposals.stream()
                .filter(p -> p.startDate().equals(LocalDate.of(2027, 12, 25)))
                .findFirst().orElseThrow();
        assertThat(weihnachten.endDate()).isEqualTo(LocalDate.of(2028, 1, 2));
        assertThat(weihnachten.leaveDays()).isEqualTo(5);
        assertThat(weihnachten.freeDays()).isEqualTo(9);
        assertThat(weihnachten.freeDaysPerLeaveDay()).isEqualByComparingTo("1.80");
        // 25.12. und 26.12. sind Samstag und Sonntag, der 1.1.2028 ein Samstag – kein Feiertag erspart einen Urlaubstag.
        assertThat(weihnachten.holidaysUsed()).isZero();
        assertThat(weihnachten.holidays()).extracting(Holiday::date).containsExactly(
                LocalDate.of(2027, 12, 25), LocalDate.of(2027, 12, 26), LocalDate.of(2028, 1, 1));
        // Kein Brückentag: der 1.1.2028 ist ein Samstag, der 31.12. ein normaler Urlaubstag.
        assertThat(weihnachten.bridgeDays()).isEmpty();
        assertThat(weihnachten.leaveDaysByYear()).containsExactly(Map.entry(2027, 5));
        // Unter den gewöhnlichen Blöcken mit 9 freien Tagen und 5 Urlaubstagen steht Weihnachten vor jedem Monat
        // ohne Feiertag, weil drei Feiertage hineinfallen.
        assertThat(proposals).filteredOn(p -> p.freeDays() == 9 && p.leaveDays() == 5)
                .startsWith(weihnachten);
        assertThat(proposals).hasSizeLessThanOrEqualTo(LeaveBlockRecommender.MAX_ALTERNATIVES);
        // Nichts kostet mehr als bestellt, nichts überlappt.
        for (int i = 0; i < proposals.size(); i++) {
            assertThat(proposals.get(i).leaveDays()).isLessThanOrEqualTo(5);
            for (int j = i + 1; j < proposals.size(); j++) {
                LeaveBlockRecommender.Proposal x = proposals.get(i);
                LeaveBlockRecommender.Proposal y = proposals.get(j);
                assertThat(x.startDate()).overridingErrorMessage("Blöcke %s und %s überlappen", x, y)
                        .satisfiesAnyOf(s -> assertThat(s).isAfter(y.endDate()),
                                s -> assertThat(y.startDate()).isAfter(x.endDate()));
            }
        }
    }

    @Test
    void osternGibtElfUndDasNeujahrswochenendeZehnFreieTage() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                5, year -> 30);

        // Am meisten herausholen lässt sich Ostern: Fr 19.3. genommen, Karfreitag und Ostermontag frei dazu –
        // 11 Tage für 5 Urlaubstage, der Freitag ist der Brückentag.
        LeaveBlockRecommender.Proposal ostern = proposals.getFirst();
        assertThat(ostern.startDate()).isEqualTo(LocalDate.of(2027, 3, 19));
        assertThat(ostern.endDate()).isEqualTo(LocalDate.of(2027, 3, 29));
        assertThat(ostern.leaveDays()).isEqualTo(5);
        assertThat(ostern.freeDays()).isEqualTo(11);
        assertThat(ostern.holidaysUsed()).isEqualTo(2);
        assertThat(ostern.bridgeDays()).containsExactly(LocalDate.of(2027, 3, 25));

        // Neujahr: Fr 1.1. bis So 10.1., die Woche danach genommen – 10 Tage für 5 Urlaubstage, ein Feiertag genutzt.
        LeaveBlockRecommender.Proposal neujahr = proposals.stream()
                .filter(p -> p.startDate().equals(LocalDate.of(2027, 1, 1)))
                .findFirst().orElseThrow();
        assertThat(neujahr.endDate()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(neujahr.leaveDays()).isEqualTo(5);
        assertThat(neujahr.freeDays()).isEqualTo(10);
        assertThat(neujahr.holidaysUsed()).isEqualTo(1);
        assertThat(neujahr.holidays()).extracting(Holiday::date).containsExactly(LocalDate.of(2027, 1, 1));
        assertThat(neujahr.bridgeDays()).isEmpty();
    }

    @Test
    void einUrlaubstagAmSiebtenMaiBruecktChristiHimmelfahrt() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                1, year -> 30);

        // Der früheste 5-Tage-Block für einen Urlaubstag ist Ostern: Do 25.3. genommen, Karfreitag und Ostermontag frei dazu.
        LeaveBlockRecommender.Proposal ostern = proposals.getFirst();
        assertThat(ostern.startDate()).isEqualTo(LocalDate.of(2027, 3, 25));
        assertThat(ostern.endDate()).isEqualTo(LocalDate.of(2027, 3, 29));
        assertThat(ostern.leaveDays()).isEqualTo(1);
        assertThat(ostern.freeDays()).isEqualTo(5);
        assertThat(ostern.bridgeDays()).containsExactly(LocalDate.of(2027, 3, 25));

        LeaveBlockRecommender.Proposal himmelfahrt = proposals.stream()
                .filter(p -> p.startDate().equals(LocalDate.of(2027, 5, 6)))
                .findFirst().orElseThrow();
        assertThat(himmelfahrt.endDate()).isEqualTo(LocalDate.of(2027, 5, 9));
        assertThat(himmelfahrt.leaveDays()).isEqualTo(1);
        assertThat(himmelfahrt.freeDays()).isEqualTo(4);
        assertThat(himmelfahrt.freeDaysPerLeaveDay()).isEqualByComparingTo("4.00");
        assertThat(himmelfahrt.holidaysUsed()).isEqualTo(1);
        assertThat(himmelfahrt.holidays()).extracting(Holiday::date).containsExactly(LocalDate.of(2027, 5, 6));
        assertThat(himmelfahrt.bridgeDays()).containsExactly(LocalDate.of(2027, 5, 7));
    }

    @Test
    void ohneFeiertagsdienstBleibenNurWochenenden() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(Map.of(), Set.of(), Set.of()),
                5, year -> 30);

        LeaveBlockRecommender.Proposal best = proposals.getFirst();
        // Fünf Arbeitstage nehmen und zwei Wochenenden dazu: 9 Tage am Stück frei für 5 Urlaubstage.
        assertThat(best.leaveDays()).isEqualTo(5);
        assertThat(best.freeDays()).isEqualTo(9);
        assertThat(best.startDate().plusDays(8)).isEqualTo(best.endDate());
        assertThat(best.holidays()).isEmpty();
        assertThat(best.bridgeDays()).isEmpty();
        assertThat(best.holidaysUsed()).isZero();
    }

    @Test
    void einBlockUberDenJahreswechselZahltAufBeideKontingente() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                10, year -> 5);

        LeaveBlockRecommender.Proposal best = proposals.getFirst();
        // Mit je 5 Resttagen im Jahr geht ein Block über 10 Urlaubstage nur über den Jahreswechsel: Sa 25.12.2027 bis
        // So 9.1.2028 – 5 Urlaubstage aus 2027, 5 aus 2028, Neujahr am Samstag und das Wochenende danach mit dabei;
        // 16 Tage am Stück frei.
        assertThat(best.startDate()).isEqualTo(LocalDate.of(2027, 12, 25));
        assertThat(best.endDate()).isEqualTo(LocalDate.of(2028, 1, 9));
        assertThat(best.leaveDays()).isEqualTo(10);
        assertThat(best.freeDays()).isEqualTo(16);
        assertThat(best.holidaysUsed()).isZero();
        assertThat(best.leaveDaysByYear()).containsExactly(Map.entry(2027, 5), Map.entry(2028, 5));
    }

    @Test
    void einBlockUberDenJahreswechselRespektiertDasZweiteKontingent() {
        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                10, year -> year == 2028 ? 0 : 5);

        // Ohne Kontingent in 2028 endet der Weihnachtsblock am Sonntag; das Wochenende nach Neujahr bleibt frei dazu.
        LeaveBlockRecommender.Proposal weihnachten = proposals.stream()
                .filter(p -> p.startDate().equals(LocalDate.of(2027, 12, 25)))
                .findFirst().orElseThrow();
        assertThat(weihnachten.endDate()).isEqualTo(LocalDate.of(2028, 1, 2));
        assertThat(weihnachten.leaveDays()).isEqualTo(5);
        assertThat(weihnachten.leaveDaysByYear()).containsExactly(Map.entry(2027, 5));
        assertThat(proposals).allSatisfy(p -> assertThat(p.leaveDaysByYear()).doesNotContainKey(2028));
    }

    @Test
    void gesperrteUndVerplanteTageBleibenAußenVor() {
        Set<LocalDate> blocked = Set.of(LocalDate.of(2027, 12, 28));
        Set<LocalDate> taken = Set.of(LocalDate.of(2027, 12, 29));

        List<LeaveBlockRecommender.Proposal> proposals = recommender.rank(calendar(NRW_HOLIDAYS, blocked, taken),
                5, year -> 30);

        assertThat(proposals).isNotEmpty();
        for (LeaveBlockRecommender.Proposal proposal : proposals) {
            for (LocalDate date = proposal.startDate(); !date.isAfter(proposal.endDate()); date = date.plusDays(1)) {
                assertThat(blocked).doesNotContain(date);
                assertThat(taken).doesNotContain(date);
            }
        }
        assertThat(proposals).noneMatch(p -> p.startDate().equals(LocalDate.of(2027, 12, 25)));
    }

    @Test
    void mehrereBlockeTeilenSichDieUrlaubstage() {
        List<LeaveBlockRecommender.Proposal> plan = recommender.plan(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                10, 2, year -> 30);

        assertThat(plan).hasSize(2);
        assertThat(plan).extracting(LeaveBlockRecommender.Proposal::startDate).isSorted();
        assertThat(plan.get(1).startDate()).isAfter(plan.get(0).endDate());
        // Der Plan beginnt am Neujahrswochenende und streut die 10 Urlaubstage so, dass 21 Tage frei werden –
        // so viel wie Neujahr (10 frei für 5) plus Ostern (11 frei für 5). Jeder Block bleibt im Budget.
        assertThat(plan.get(0).startDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(plan.stream().mapToInt(LeaveBlockRecommender.Proposal::leaveDays).sum()).isEqualTo(10);
        assertThat(plan.stream().mapToInt(LeaveBlockRecommender.Proposal::freeDays).sum()).isEqualTo(21);
        assertThat(plan).allSatisfy(p -> assertThat(p.leaveDays()).isLessThanOrEqualTo(10));
    }

    @Test
    void mehrereBlockeUeberschreitenDasBudgetNie() {
        List<LeaveBlockRecommender.Proposal> plan = recommender.plan(calendar(NRW_HOLIDAYS, Set.of(), Set.of()),
                3, 2, year -> 30);

        assertThat(plan).hasSize(2);
        assertThat(plan.stream().mapToInt(LeaveBlockRecommender.Proposal::leaveDays).sum()).isLessThanOrEqualTo(3);
        assertThat(plan.stream().mapToInt(LeaveBlockRecommender.Proposal::freeDays).sum())
                .isGreaterThanOrEqualTo(6);
    }

    @Test
    void ohneUrlaubstageGibtEsKeinenBlock() {
        assertThat(recommender.rank(calendar(NRW_HOLIDAYS, Set.of(), Set.of()), 0, year -> 30)).isEmpty();
    }
}
