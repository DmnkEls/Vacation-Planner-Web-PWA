package com.dmnkels.vacationplanner.integrations.routing;

import com.dmnkels.vacationplanner.integrations.Outages;
import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute.RoutePoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiFunction;

/**
 * Strecke und Fahrzeit für Autofahrten: erst OSRM, dann Valhalla, sonst die Luftlinie ohne Zeit. Beide Dienste erlauben
 * höchstens eine Anfrage je Sekunde, deshalb laufen Abrufe nacheinander und Ergebnisse bleiben im Prozess gespeichert.
 */
@Service
public class RoutingService {

    private static final Logger log = LoggerFactory.getLogger(RoutingService.class);
    static final int MAX_ENTRIES = 500;
    static final Duration KEEP = Duration.ofDays(30);
    /** Nach einem Ausfall bald neu versuchen, aber nicht bei jedem Öffnen der Seite. */
    static final Duration KEEP_LINE = Duration.ofMinutes(15);
    /**
     * Die Dienste setzen Start und Ziel auf die nächste Straße, egal wie weit sie weg ist: Ein Punkt im Atlantik ergab
     * eine Route ab Portugal. Weiter als das gilt eine Antwort nicht als Route zwischen diesen Orten.
     */
    static final int MAX_SNAP_M = 5_000;

    private record Kept(DrivingRoute route, Instant until) {
    }

    private final RoutingClient client;
    private final Clock clock;
    private final long gapMs;
    private final ReentrantLock turn = new ReentrantLock(true);
    private long lastCall;
    private final Map<String, Kept> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Kept> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    @Autowired
    public RoutingService(RoutingClient client) {
        this(client, Clock.systemUTC(), 1_100);
    }

    RoutingService(RoutingClient client, Clock clock, long gapMs) {
        this.client = client;
        this.clock = clock;
        this.gapMs = gapMs;
    }

    public DrivingRoute route(double fromLat, double fromLon, double toLat, double toLon) {
        validate(fromLat, fromLon);
        validate(toLat, toLon);
        RoutePoint from = new RoutePoint(fromLat, fromLon);
        RoutePoint to = new RoutePoint(toLat, toLon);
        // ~11 m genau, wie auch die Anfrage an die Dienste
        String key = String.format(Locale.ROOT, "%.4f,%.4f;%.4f,%.4f", fromLat, fromLon, toLat, toLon);
        DrivingRoute known = cached(key);
        if (known != null) {
            return known;
        }
        boolean mine = false;
        try {
            mine = turn.tryLock(10, TimeUnit.SECONDS);
            if (!mine) {
                return line(from, to); // Stau vor dem Dienst: nicht merken, der nächste Aufruf versucht es wieder
            }
            known = cached(key); // inzwischen von einem anderen Aufruf geholt?
            if (known != null) {
                return known;
            }
            DrivingRoute found = attempt("osrm", client::osrm, from, to);
            if (found == null) {
                found = attempt("valhalla", client::valhalla, from, to);
            }
            DrivingRoute result = found == null ? line(from, to) : found;
            synchronized (cache) {
                cache.put(key, new Kept(result, clock.instant().plus(found == null ? KEEP_LINE : KEEP)));
            }
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return line(from, to);
        } finally {
            if (mine) {
                turn.unlock();
            }
        }
    }

    private DrivingRoute cached(String key) {
        synchronized (cache) {
            Kept entry = cache.get(key);
            return entry != null && clock.instant().isBefore(entry.until()) ? entry.route() : null;
        }
    }

    /** Ergebnis des Dienstes oder {@code null}, wenn er ausfällt oder zwischen den Orten keine Straße kennt. */
    private DrivingRoute attempt(String service, BiFunction<RoutePoint, RoutePoint, DrivingRoute> call,
                                 RoutePoint from, RoutePoint to) throws InterruptedException {
        long wait = lastCall + gapMs - System.currentTimeMillis();
        if (wait > 0) {
            Thread.sleep(Math.min(wait, gapMs));
        }
        lastCall = System.currentTimeMillis();
        try {
            DrivingRoute route = call.apply(from, to);
            Outages.ok(service);
            return near(from, route.line().getFirst()) && near(to, route.line().getLast()) ? route : null;
        } catch (HttpClientErrorException.BadRequest e) {
            Outages.ok(service); // beide Dienste melden „keine Route“ mit 400 – der Dienst selbst läuft
            return null;
        } catch (RuntimeException e) {
            // Ohne Koordinaten im Log: Start oder Ziel kann eine private Adresse sein.
            log.warn("[routing] {} nicht nutzbar: {}", service, e.getClass().getSimpleName());
            Outages.failed(service, new IllegalStateException(e.getClass().getSimpleName()));
            return null;
        }
    }

    private static boolean near(RoutePoint wanted, RoutePoint actual) {
        return Geo.distanceMeters(wanted.lat(), wanted.lon(), actual.lat(), actual.lon()) <= MAX_SNAP_M;
    }

    private static DrivingRoute line(RoutePoint from, RoutePoint to) {
        return new DrivingRoute(Geo.distanceMeters(from.lat(), from.lon(), to.lat(), to.lon()), null, "LINE", List.of(from, to));
    }

    private static void validate(double lat, double lon) {
        if (!(lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180)) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
    }
}
