package com.dmnkels.vacationplanner.integrations.flights;

import com.dmnkels.vacationplanner.common.domain.DomainEvent;
import com.dmnkels.vacationplanner.common.domain.TripFlights;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Flugstatus (#159): wann abgefragt wird, was gespeichert und gemeldet wird – mit einer Quelle als Fake. */
class FlightStatusServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T09:00:00Z"); // 10:00 in Frankfurt
    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID ROUTE = UUID.randomUUID();
    private static final OffsetDateTime DEP = OffsetDateTime.parse("2026-12-08T11:00:00+01:00"); // in einer Stunde
    private static final OffsetDateTime ARR = OffsetDateTime.parse("2026-12-08T13:35:00-05:00");

    /** Quelle mit Antworten aus der Warteschlange; zählt die Abfragen. */
    static final class FakeSource implements FlightStatusSource {
        boolean available = true;
        Optional<FlightStatus> answer = Optional.empty();
        RuntimeException failure;
        int calls;

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public Optional<FlightStatus> lookup(FlightNumbers.Parsed flight, LocalDate day, String from, String to) {
            calls++;
            if (failure != null) {
                throw failure;
            }
            return answer;
        }
    }

    private final FakeSource source = new FakeSource();
    private final FlightStatusRepository repository = mock(FlightStatusRepository.class);
    private final FlightQuota quota = mock(FlightQuota.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<TripFlights> provider = mock(ObjectProvider.class);
    private final TripFlights port = mock(TripFlights.class);
    private final EventBus events = mock(EventBus.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final TripAccess access = mock(TripAccess.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<DomainEvent> published = new ArrayList<>();

    private FlightStatusService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(provider.getIfAvailable()).thenReturn(port);
        when(quota.tryUse(anyString(), anyInt())).thenReturn(true);
        when(port.flightsDeparting(any(), any())).thenReturn(List.of(
                new TripFlights.Flight(ROUTE, TRIP, "FRA", "JFK", "LH 400", DEP, ARR)));
        doAnswer(i -> {
            ((Consumer<Object>) i.getArgument(0)).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        doAnswer(i -> {
            published.add(i.getArgument(0));
            return null;
        }).when(events).publish(any());
        service = new FlightStatusService(source, repository, quota, provider, events, tx, access, clock, true, 800);
    }

    private static FlightStatus delayed() {
        return new FlightStatus("OutGate", false, false, false, false, LocalDateTime.of(2026, 12, 8, 11, 0),
                LocalDateTime.of(2026, 12, 8, 13, 35), OffsetDateTime.parse("2026-12-08T11:25:00+01:00"),
                OffsetDateTime.parse("2026-12-08T13:53:00-05:00"), "Z16", "1", "1");
    }

    private FlightStatusRepository.Row savedRow() {
        ArgumentCaptor<FlightStatusRepository.Row> captor = ArgumentCaptor.forClass(FlightStatusRepository.Row.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void verspaetungWirdGespeichertUndEinmalGemeldet() {
        source.answer = Optional.of(delayed());

        service.run();

        FlightStatusRepository.Row row = savedRow();
        assertThat(row.routeId()).isEqualTo(ROUTE);
        assertThat(row.flight()).isEqualTo("LH 400");
        assertThat(row.plannedDeparture()).isEqualTo(DEP);
        assertThat(row.expectedDeparture()).isEqualTo(OffsetDateTime.parse("2026-12-08T11:25:00+01:00"));
        assertThat(row.notifiedState()).isEqualTo("DELAYED");
        assertThat(row.notifiedDeparture()).isEqualTo(OffsetDateTime.parse("2026-12-08T11:25:00+01:00"));
        assertThat(published).singleElement().isInstanceOfSatisfying(FlightStatusChanged.class, e -> {
            assertThat(e.tripId()).isEqualTo(TRIP);
            assertThat(e.routeId()).isEqualTo(ROUTE);
            assertThat(e.title()).isEqualTo("Flug LH 400: 25 Min. später");
        });
        assertThat(published.get(0).aggregateId()).isEqualTo(TRIP);
    }

    @Test
    void unveraenderterStandMeldetNichtNochmal() {
        source.answer = Optional.of(delayed());
        when(repository.findByRoutes(any())).thenReturn(List.of(new FlightStatusRepository.Row(ROUTE, TRIP, "LH 400",
                "OutGate", false, false, false, false, DEP, ARR, OffsetDateTime.parse("2026-12-08T11:25:00+01:00"),
                OffsetDateTime.parse("2026-12-08T13:53:00-05:00"), "Z16", "1", "1",
                OffsetDateTime.parse("2026-12-08T11:25:00+01:00"), OffsetDateTime.parse("2026-12-08T13:53:00-05:00"),
                "DELAYED", NOW.minus(Duration.ofMinutes(40)))));

        service.run();

        assertThat(source.calls).isEqualTo(1);
        assertThat(published).isEmpty();
        assertThat(savedRow().notifiedState()).isEqualTo("DELAYED");
    }

    @Test
    void ohneSchluesselOderAusgeschaltetKeineAbfrage() {
        source.available = false;

        service.run();

        assertThat(service.active()).isFalse();
        assertThat(source.calls).isZero();
        verify(port, never()).flightsDeparting(any(), any());
        FlightStatusService off = new FlightStatusService(new FakeSource(), repository, quota, provider, events, tx,
                access, clock, false, 800);
        assertThat(off.active()).isFalse();
    }

    @Test
    void monatsgrenzeStopptDieAbfragen() {
        when(quota.tryUse(anyString(), anyInt())).thenReturn(false);

        service.run();

        assertThat(source.calls).isZero();
        verify(repository, never()).save(any());
    }

    @Test
    void zaehltJedeAbfrageImRichtigenMonatGegenDieGrenze() {
        service.run();

        verify(quota).tryUse("2026-12", 800);
    }

    @Test
    void zuvieleAnfragenPausierenDenLauf() {
        source.failure = new FlightStatusSource.FlightLookupException("OAG antwortet mit HTTP 429", true, null);

        service.run();
        service.run();

        assertThat(source.calls).isEqualTo(1);
        verify(repository, never()).save(any());
    }

    @Test
    void einFehlerWirdNichtSofortWiederholt() {
        source.failure = new FlightStatusSource.FlightLookupException("OAG nicht erreichbar", false, null);

        service.run();
        service.run();

        assertThat(source.calls).isEqualTo(1);
    }

    @Test
    void unbekannterFlugWirdVermerktOhneMeldung() {
        source.answer = Optional.empty();

        service.run();

        FlightStatusRepository.Row row = savedRow();
        assertThat(row.state()).isNull();
        assertThat(row.expectedDeparture()).isNull();
        assertThat(published).isEmpty();
    }

    @Test
    void kuerzlichAbgefragteFluegeWartenAb() {
        when(repository.findByRoutes(any())).thenReturn(List.of(new FlightStatusRepository.Row(ROUTE, TRIP, "LH 400",
                null, false, false, false, false, DEP, ARR, null, null, null, null, null, null, null, null,
                NOW.minus(Duration.ofMinutes(5)))));

        service.run();

        assertThat(source.calls).isZero();
    }

    @Test
    void fluegeOhneLesbareNummerWerdenUebersprungen() {
        when(port.flightsDeparting(any(), any())).thenReturn(List.of(
                new TripFlights.Flight(ROUTE, TRIP, "FRA", "JFK", "Lufthansa", DEP, ARR)));

        service.run();

        assertThat(source.calls).isZero();
        verify(quota, never()).tryUse(anyString(), anyInt());
    }

    @Test
    void statusDerReiseBrauchtZugriffUndRechnetVerspaetungen() {
        UUID user = UUID.randomUUID();
        when(repository.findByTrip(TRIP)).thenReturn(List.of(new FlightStatusRepository.Row(ROUTE, TRIP, "LH 400",
                "OutGate", false, false, false, false, DEP, ARR, OffsetDateTime.parse("2026-12-08T11:25:00+01:00"),
                OffsetDateTime.parse("2026-12-08T13:53:00-05:00"), "Z16", "1", "1", null, null, null, NOW)));

        List<FlightStatusView> views = service.statusOf(TRIP, user);

        verify(access).requireView(TRIP, user);
        assertThat(views).singleElement().satisfies(v -> {
            assertThat(v.routeId()).isEqualTo(ROUTE);
            assertThat(v.departureDelayMinutes()).isEqualTo(25);
            assertThat(v.arrivalDelayMinutes()).isEqualTo(18);
            assertThat(v.departureGate()).isEqualTo("Z16");
        });
    }
}
