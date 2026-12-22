package com.dmnkels.vacationplanner.integrations.flights;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class FlightChangesTest {

    private static final OffsetDateTime PLANNED_DEP = OffsetDateTime.parse("2026-12-08T11:00:00+01:00");
    private static final OffsetDateTime PLANNED_ARR = OffsetDateTime.parse("2026-12-08T13:35:00-05:00");

    private static FlightChanges.Known known(OffsetDateTime notifiedDep, OffsetDateTime notifiedArr, String state) {
        return new FlightChanges.Known("LH 400", "FRA", "JFK", PLANNED_DEP, PLANNED_ARR, notifiedDep, notifiedArr, state);
    }

    private static FlightStatus status(boolean departed, boolean arrived, String dep, String arr, boolean cancelled,
                                       boolean diverted, String gate) {
        return new FlightStatus(null, cancelled, diverted, departed, arrived, LocalDateTime.of(2026, 12, 8, 11, 0),
                LocalDateTime.of(2026, 12, 8, 13, 35), dep == null ? null : OffsetDateTime.parse(dep),
                arr == null ? null : OffsetDateTime.parse(arr), gate, "1", "1");
    }

    @Test
    void keineMeldungBeiKleinerAbweichung() {
        FlightStatus s = status(false, false, "2026-12-08T11:10:00+01:00", "2026-12-08T13:45:00-05:00", false, false, "Z16");

        assertThat(FlightChanges.detect(known(null, null, null), s)).isEmpty();
    }

    @Test
    void meldetVerspaetungAb15MinutenMitGegenueberstellung() {
        FlightStatus s = status(false, false, "2026-12-08T11:25:00+01:00", "2026-12-08T13:53:00-05:00", false, false, "Z16");

        FlightChanges.Change change = FlightChanges.detect(known(null, null, null), s).orElseThrow();

        assertThat(change.title()).isEqualTo("Flug LH 400: 25 Min. später");
        assertThat(change.body()).isEqualTo(
                "Abflug FRA jetzt 11:25 statt 11:00 Uhr, Ankunft JFK 13:53 statt 13:35 Uhr. Gate Z16.");
        assertThat(change.notifiedState()).isEqualTo(FlightChanges.DELAYED);
        assertThat(change.notifiedDeparture()).isEqualTo(OffsetDateTime.parse("2026-12-08T11:25:00+01:00"));
    }

    @Test
    void waechstDieVerspaetungWirdNurBeiNeuenFuenfzehnMinutenGemeldet() {
        OffsetDateTime notified = OffsetDateTime.parse("2026-12-08T11:25:00+01:00");
        FlightStatus fuenfMinutenMehr = status(false, false, "2026-12-08T11:30:00+01:00", null, false, false, null);
        FlightStatus zwanzigMinutenMehr = status(false, false, "2026-12-08T11:45:00+01:00", null, false, false, null);

        assertThat(FlightChanges.detect(known(notified, null, FlightChanges.DELAYED), fuenfMinutenMehr)).isEmpty();
        FlightChanges.Change change = FlightChanges.detect(known(notified, null, FlightChanges.DELAYED), zwanzigMinutenMehr).orElseThrow();
        assertThat(change.title()).isEqualTo("Flug LH 400: 45 Min. später");
    }

    @Test
    void meldetFrueherenAbflugUndStundenFormat() {
        FlightStatus frueher = status(false, false, "2026-12-08T10:40:00+01:00", null, false, false, null);
        FlightStatus langeVerspaetung = status(false, false, "2026-12-08T12:05:00+01:00", null, false, false, null);

        assertThat(FlightChanges.detect(known(null, null, null), frueher).orElseThrow().title())
                .isEqualTo("Flug LH 400: 20 Min. früher");
        assertThat(FlightChanges.detect(known(null, null, null), langeVerspaetung).orElseThrow().title())
                .isEqualTo("Flug LH 400: 1 Std. 05 Min. später");
    }

    @Test
    void meldetWiederPlanmaessigNachEinerVerspaetungsmeldung() {
        OffsetDateTime notified = OffsetDateTime.parse("2026-12-08T11:30:00+01:00");
        FlightStatus s = status(false, false, "2026-12-08T11:05:00+01:00", null, false, false, null);

        FlightChanges.Change change = FlightChanges.detect(known(notified, null, FlightChanges.DELAYED), s).orElseThrow();

        assertThat(change.title()).isEqualTo("Flug LH 400: wieder planmäßig");
        assertThat(change.notifiedState()).isNull();
    }

    @Test
    void meldetAusfallEinmalig() {
        FlightStatus cancelled = status(false, false, null, null, true, false, null);

        FlightChanges.Change first = FlightChanges.detect(known(null, null, null), cancelled).orElseThrow();

        assertThat(first.title()).isEqualTo("Flug LH 400 ausgefallen");
        assertThat(first.notifiedState()).isEqualTo(FlightChanges.CANCELLED);
        assertThat(FlightChanges.detect(known(null, null, FlightChanges.CANCELLED), cancelled)).isEmpty();
    }

    @Test
    void meldetUmleitungEinmalig() {
        FlightStatus diverted = status(true, false, "2026-12-08T11:15:00+01:00", null, false, true, null);

        assertThat(FlightChanges.detect(known(null, null, null), diverted).orElseThrow().title())
                .isEqualTo("Flug LH 400 umgeleitet");
        assertThat(FlightChanges.detect(known(null, null, FlightChanges.DIVERTED), diverted)).isEmpty();
    }

    @Test
    void nachEinerMeldungZaehltInDerLuftNurDieAnkunftMitDreissigMinutenSchwelle() {
        FlightStatus kleinereAbweichung = status(true, false, "2026-12-08T11:15:00+01:00", "2026-12-08T14:00:00-05:00", false, false, null);
        FlightStatus grosseAbweichung = status(true, false, "2026-12-08T11:15:00+01:00", "2026-12-08T14:20:00-05:00", false, false, null);

        assertThat(FlightChanges.detect(known(PLANNED_DEP.plusMinutes(15), null, FlightChanges.DELAYED), kleinereAbweichung)).isEmpty();
        FlightChanges.Change change = FlightChanges.detect(known(null, null, null), grosseAbweichung).orElseThrow();
        assertThat(change.title()).isEqualTo("Flug LH 400: Ankunft 45 Min. später");
        assertThat(change.body()).isEqualTo("Landung JFK jetzt voraussichtlich 14:20 statt 13:35 Uhr.");
    }

    @Test
    void ersteVerspaetungNachDemAbflugWirdAb15MinutenEinmalGemeldet() {
        FlightStatus s = status(true, false, "2026-12-08T11:20:00+01:00", "2026-12-08T13:55:00-05:00", false, false, null);
        FlightStatus klein = status(true, false, "2026-12-08T11:20:00+01:00", "2026-12-08T13:45:00-05:00", false, false, null);

        FlightChanges.Change change = FlightChanges.detect(known(null, null, null), s).orElseThrow();

        assertThat(change.title()).isEqualTo("Flug LH 400: Ankunft 20 Min. später");
        assertThat(FlightChanges.detect(known(change.notifiedDeparture(), change.notifiedArrival(), change.notifiedState()), s)).isEmpty();
        assertThat(FlightChanges.detect(known(null, null, null), klein)).isEmpty();
    }

    @Test
    void verspaeteterAbflugOhneErwarteteLandungWirdEinmalGemeldet() {
        FlightStatus s = status(true, false, "2026-12-08T11:20:00+01:00", null, false, false, null);
        FlightStatus klein = status(true, false, "2026-12-08T11:10:00+01:00", null, false, false, null);
        FlightStatus ohneZeit = status(true, false, null, null, false, false, null);

        FlightChanges.Change change = FlightChanges.detect(known(null, null, null), s).orElseThrow();

        assertThat(change.title()).isEqualTo("Flug LH 400: 20 Min. später");
        assertThat(change.body()).isEqualTo("Abflug FRA war 11:20 statt 11:00 Uhr.");
        assertThat(FlightChanges.detect(known(change.notifiedDeparture(), change.notifiedArrival(), change.notifiedState()), s)).isEmpty();
        assertThat(FlightChanges.detect(known(null, null, null), klein)).isEmpty();
        assertThat(FlightChanges.detect(known(null, null, null), ohneZeit)).isEmpty();
    }

    @Test
    void nachDerLandungKeineMeldungMehr() {
        FlightStatus s = status(true, true, "2026-12-08T11:15:00+01:00", "2026-12-08T15:00:00-05:00", false, false, null);

        assertThat(FlightChanges.detect(known(null, null, null), s)).isEmpty();
    }

    @Test
    void ohneStatusOderZeitKeineMeldung() {
        assertThat(FlightChanges.detect(known(null, null, null), null)).isEmpty();
        assertThat(FlightChanges.detect(known(null, null, null), status(false, false, null, null, false, false, null))).isEmpty();
    }
}
