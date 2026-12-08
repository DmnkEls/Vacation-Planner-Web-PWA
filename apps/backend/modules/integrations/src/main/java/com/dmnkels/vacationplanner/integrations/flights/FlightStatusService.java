package com.dmnkels.vacationplanner.integrations.flights;

import com.dmnkels.vacationplanner.common.domain.TripFlights;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.integrations.Outages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flugstatus (#159): Flüge mit Flugnummer werden kurz vor und während des Flugs bei OAG abgefragt; ändert sich etwas
 * Wesentliches (Verspätung ab 15 Minuten, Ausfall, Umleitung), entsteht ein {@link FlightStatusChanged} für die
 * Benachrichtigung. Die eingetragenen Zeiten der Strecke bleiben unverändert – die App zeigt die ursprüngliche und die
 * aktuelle Zeit nebeneinander. Abfragen sind knapp: Stufenplan in {@link FlightPolling}, harte Monatsgrenze in
 * {@link FlightQuota}.
 */
@Service
public class FlightStatusService {

    private static final Logger log = LoggerFactory.getLogger(FlightStatusService.class);
    private static final Duration RETRY_AFTER_FAILURE = Duration.ofMinutes(10);
    private static final Duration PAUSE_AFTER_RATE_LIMIT = Duration.ofMinutes(30);
    private static final Duration KEEP_ROWS = Duration.ofDays(14);

    private final FlightStatusSource source;
    private final FlightStatusRepository repository;
    private final FlightQuota quota;
    private final ObjectProvider<TripFlights> flights;
    private final EventBus events;
    private final TransactionTemplate tx;
    private final TripAccess access;
    private final Clock clock;
    private final boolean enabled;
    private final int monthlyLimit;

    private final Map<UUID, Instant> lastAttempt = new ConcurrentHashMap<>();
    private volatile Instant pausedUntil = Instant.EPOCH;
    private volatile String limitWarnedFor = "";

    public FlightStatusService(FlightStatusSource source, FlightStatusRepository repository, FlightQuota quota,
                               ObjectProvider<TripFlights> flights, EventBus events, TransactionTemplate tx,
                               TripAccess access, Clock clock,
                               @Value("${app.flights.enabled:true}") boolean enabled,
                               @Value("${app.flights.monthly-limit:800}") int monthlyLimit) {
        this.source = source;
        this.repository = repository;
        this.quota = quota;
        this.flights = flights;
        this.events = events;
        this.tx = tx;
        this.access = access;
        this.clock = clock;
        this.enabled = enabled;
        this.monthlyLimit = monthlyLimit;
    }

    /** Ob die Anwendung Flugstatus abfragt (Schalter an und Schlüssel eingerichtet). */
    public boolean active() {
        return enabled && source.available();
    }

    @Scheduled(fixedDelayString = "${app.flights.poll-interval:PT10M}", initialDelayString = "${app.flights.initial-delay:PT1M}")
    public void poll() {
        try {
            run();
        } catch (RuntimeException e) {
            log.warn("[FLIGHTS] Lauf abgebrochen: {}", e.toString());
        }
    }

    /** Ein Durchgang; öffentlich für Tests. */
    public void run() {
        if (!active()) {
            return;
        }
        Instant now = clock.instant();
        if (now.isBefore(pausedUntil)) {
            return;
        }
        TripFlights port = flights.getIfAvailable();
        if (port == null) {
            return;
        }
        List<TripFlights.Flight> upcoming = port.flightsDeparting(now.minus(FlightPolling.LOOKBEHIND),
                now.plus(FlightPolling.LOOKAHEAD));
        if (!upcoming.isEmpty()) {
            Map<UUID, FlightStatusRepository.Row> rows = new HashMap<>();
            repository.findByRoutes(upcoming.stream().map(TripFlights.Flight::routeId).toList())
                    .forEach(r -> rows.put(r.routeId(), r));
            for (TripFlights.Flight flight : upcoming) {
                if (!check(flight, rows.get(flight.routeId()), now)) {
                    break;
                }
            }
        }
        repository.deleteCheckedBefore(now.minus(KEEP_ROWS));
    }

    /** {@code false}, wenn der Durchgang enden soll (Limit erreicht oder Anbieter bittet um Pause). */
    private boolean check(TripFlights.Flight flight, FlightStatusRepository.Row previous, Instant now) {
        Optional<FlightNumbers.Parsed> parsed = FlightNumbers.parse(flight.number());
        if (parsed.isEmpty()) {
            return true;
        }
        boolean finished = previous != null && (previous.arrived() || previous.cancelled());
        if (!FlightPolling.due(flight.departureAt().toInstant(), flight.arrivalAt().toInstant(),
                previous == null ? null : previous.checkedAt(), finished, now)) {
            return true;
        }
        Instant tried = lastAttempt.get(flight.routeId());
        if (tried != null && tried.plus(RETRY_AFTER_FAILURE).isAfter(now)) {
            return true;
        }
        String month = YearMonth.from(now.atOffset(ZoneOffset.UTC)).toString();
        if (!quota.tryUse(month, monthlyLimit)) {
            if (!month.equals(limitWarnedFor)) {
                limitWarnedFor = month;
                log.warn("[FLIGHTS] Monatsgrenze von {} Abfragen erreicht – bis zum Monatswechsel kein Flugstatus mehr.",
                        monthlyLimit);
            }
            return false;
        }
        lastAttempt.put(flight.routeId(), now);
        Optional<FlightStatus> status;
        try {
            status = source.lookup(parsed.get(), flight.departureAt().toLocalDate(), flight.fromCode(), flight.toCode());
            Outages.ok("oag");
        } catch (FlightStatusSource.FlightLookupException e) {
            Outages.failed("oag", e);
            log.warn("[FLIGHTS] Abfrage für {} fehlgeschlagen: {}", parsed.get().display(), e.getMessage());
            if (e.rateLimited()) {
                pausedUntil = now.plus(PAUSE_AFTER_RATE_LIMIT);
                return false;
            }
            return true;
        }
        store(flight, parsed.get(), previous, status.orElse(null), now);
        lastAttempt.remove(flight.routeId());
        return true;
    }

    private void store(TripFlights.Flight flight, FlightNumbers.Parsed parsed, FlightStatusRepository.Row previous,
                       FlightStatus status, Instant now) {
        OffsetDateTime notifiedDeparture = previous == null ? null : previous.notifiedDeparture();
        OffsetDateTime notifiedArrival = previous == null ? null : previous.notifiedArrival();
        String notifiedState = previous == null ? null : previous.notifiedState();

        FlightChanges.Known known = new FlightChanges.Known(parsed.display(), flight.fromCode(), flight.toCode(),
                flight.departureAt(), flight.arrivalAt(), notifiedDeparture, notifiedArrival, notifiedState);
        Optional<FlightChanges.Change> change = FlightChanges.detect(known, status);
        if (change.isPresent()) {
            notifiedDeparture = change.get().notifiedDeparture();
            notifiedArrival = change.get().notifiedArrival();
            notifiedState = change.get().notifiedState();
        }
        FlightStatusRepository.Row row = new FlightStatusRepository.Row(flight.routeId(), flight.tripId(),
                parsed.display(), status == null ? null : status.state(), status != null && status.cancelled(),
                status != null && status.diverted(), status != null && status.departed(),
                status != null && status.arrived(), flight.departureAt(), flight.arrivalAt(),
                status == null ? null : status.expectedDeparture(), status == null ? null : status.expectedArrival(),
                status == null ? null : status.departureGate(), status == null ? null : status.departureTerminal(),
                status == null ? null : status.arrivalTerminal(), notifiedDeparture, notifiedArrival, notifiedState, now);
        tx.executeWithoutResult(s -> {
            repository.save(row);
            change.ifPresent(c -> events.publish(new FlightStatusChanged(null, flight.tripId(), flight.routeId(),
                    c.title(), c.body(), now)));
        });
        change.ifPresent(c -> log.info("[FLIGHTS] {}: {}", parsed.display(), c.title()));
    }

    /** Stand aller Flüge einer Reise für die App; wer die Reise nicht sehen darf, bekommt 404. */
    public List<FlightStatusView> statusOf(UUID tripId, UUID userId) {
        access.requireView(tripId, userId);
        return repository.findByTrip(tripId).stream().map(FlightStatusService::view).toList();
    }

    static FlightStatusView view(FlightStatusRepository.Row r) {
        return new FlightStatusView(r.routeId(), r.flight(), r.state(), r.cancelled(), r.diverted(), r.departed(), r.arrived(),
                r.plannedDeparture(), r.expectedDeparture(), r.plannedArrival(), r.expectedArrival(),
                delay(r.plannedDeparture(), r.expectedDeparture()), delay(r.plannedArrival(), r.expectedArrival()),
                r.departureGate(), r.departureTerminal(), r.arrivalTerminal(), r.checkedAt());
    }

    private static Integer delay(OffsetDateTime planned, OffsetDateTime expected) {
        if (planned == null || expected == null) {
            return null;
        }
        return (int) Duration.between(planned.toInstant(), expected.toInstant()).toMinutes();
    }

    /** Beim Löschen einer Reise (TripDeleted). */
    public void deleteByTrip(UUID tripId) {
        repository.deleteByTrip(tripId);
    }
}
