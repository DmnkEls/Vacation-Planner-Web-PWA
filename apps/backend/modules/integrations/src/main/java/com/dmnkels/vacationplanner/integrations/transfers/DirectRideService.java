package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.Outages;
import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import com.dmnkels.vacationplanner.integrations.transfers.DirectRides.Ride;
import com.dmnkels.vacationplanner.integrations.transfers.TransitlandClient.Call;
import com.dmnkels.vacationplanner.integrations.transfers.TransitlandClient.Stop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fahrten ohne Umstieg (#17): Linien suchen, die an beiden Orten halten, und dieselbe Fahrt an beiden Haltestellen
 * ablesen. Hinweg ab einer Uhrzeit, Rückweg bis zu einer Uhrzeit. Eine Suche braucht meist höchstens zwölf
 * Abfragen; mehr sind es nachts (Fahrten nach Mitternacht können zum Vortag gehören) und bei Linien im festen Takt.
 */
@Service
public class DirectRideService {

    private static final Logger log = LoggerFactory.getLogger(DirectRideService.class);
    static final int WINDOW = 4 * 3600;
    /** So lange darf eine Fahrt dauern. */
    static final int MAX_RIDE = 2 * 3600;
    static final int AIRPORT_RADIUS_M = 1_500;
    static final int STAY_RADIUS_M = 900;
    static final int STOPS_PER_SIDE = 5;
    static final int MAX_RIDES = 3;
    static final int MAX_ENTRIES = 300;
    static final Duration KEEP = Duration.ofHours(24);
    static final Duration KEEP_FAILED = Duration.ofMinutes(15);

    private record Kept(DirectRides rides, Instant until) {
    }

    private static final class QuotaUsedUp extends RuntimeException {
    }

    private final TransitlandClient client;
    private final TransitQuota quota;
    private final int monthlyLimit;
    private final Clock clock;
    private final Map<String, Kept> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Kept> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    @Autowired
    public DirectRideService(TransitlandClient client, TransitQuota quota, @Value("${app.transit.monthly-limit:8000}") int monthlyLimit) {
        this(client, quota, monthlyLimit, Clock.systemUTC());
    }

    DirectRideService(TransitlandClient client, TransitQuota quota, int monthlyLimit, Clock clock) {
        this.client = client;
        this.quota = quota;
        this.monthlyLimit = monthlyLimit;
        this.clock = clock;
    }

    /**
     * @param at       Ortszeit: frühester Einstieg (Hinweg) bzw. späteste Ankunft (Rückweg)
     * @param arriveBy {@code true} für den Weg zum Flughafen oder Bahnhof
     */
    public DirectRides find(double fromLat, double fromLon, double toLat, double toLon, LocalDateTime at, boolean arriveBy) {
        validate(fromLat, fromLon);
        validate(toLat, toLon);
        LocalDateTime start = arriveBy ? at.minusSeconds(WINDOW) : at;
        LocalDateTime end = start.plusSeconds(WINDOW);
        if (!client.configured()) {
            return result("UNAVAILABLE", start, end, null, List.of());
        }
        String key = String.format(Locale.ROOT, "%.4f,%.4f;%.4f,%.4f;%s;%s", fromLat, fromLon, toLat, toLon, at, arriveBy);
        synchronized (this) { // eine Suche nach der anderen: schont Kontingent und Dienst, zwei Geräte fragen nicht doppelt
            Kept known = cache.get(key);
            if (known != null && clock.instant().isBefore(known.until())) {
                return known.rides();
            }
            DirectRides found;
            try {
                found = search(fromLat, fromLon, toLat, toLon, start, end, arriveBy);
                Outages.ok("transitland");
            } catch (QuotaUsedUp e) {
                log.info("[transit] Monatslimit von {} Abfragen erreicht", monthlyLimit);
                found = result("UNAVAILABLE", start, end, null, List.of());
            } catch (RuntimeException e) {
                // Ohne Meldung im Log: Sie kann die Adresse mit den Koordinaten enthalten.
                log.warn("[transit] Transitland nicht nutzbar: {}", e.getClass().getSimpleName());
                Outages.failed("transitland", new IllegalStateException(e.getClass().getSimpleName()));
                found = result("UNAVAILABLE", start, end, null, List.of());
            }
            cache.put(key, new Kept(found, clock.instant().plus("UNAVAILABLE".equals(found.status()) ? KEEP_FAILED : KEEP)));
            return found;
        }
    }

    private DirectRides search(double fromLat, double fromLon, double toLat, double toLon,
                               LocalDateTime start, LocalDateTime end, boolean arriveBy) {
        use();
        List<Stop> from = client.stops(fromLat, fromLon, arriveBy ? STAY_RADIUS_M : AIRPORT_RADIUS_M);
        if (from.isEmpty()) {
            return result("NO_LINE", start, end, null, List.of());
        }
        use();
        List<Stop> to = client.stops(toLat, toLon, arriveBy ? AIRPORT_RADIUS_M : STAY_RADIUS_M);
        Set<Long> shared = routes(from);
        shared.retainAll(routes(to));
        if (shared.isEmpty()) {
            return result("NO_LINE", start, end, null, List.of());
        }
        List<Stop> board = nearest(from, shared);
        List<Stop> alight = nearest(to, shared);

        Map<String, Ride> best = new HashMap<>();
        LocalDate compared = null;
        Map<String, Integer> rideTimes = new HashMap<>();
        for (LocalDate day : days(start)) {
            int offset = (int) Duration.between(day.atStartOfDay(), start).toSeconds();
            int boardFrom = Math.max(0, arriveBy ? offset - MAX_RIDE : offset);
            Map<Stop, List<Call>> calls = new HashMap<>();
            for (Stop s : board) {
                use();
                calls.put(s, client.calls(s.id(), day, boardFrom, offset + WINDOW));
            }
            for (Stop target : alight) {
                use();
                Map<Long, List<Call>> arrivals = client.calls(target.id(), day, Math.max(0, offset), offset + WINDOW + (arriveBy ? 0 : MAX_RIDE))
                        .stream().filter(c -> c.dropOff() && c.arrival() != null).collect(Collectors.groupingBy(Call::trip));
                for (Stop origin : board) {
                    if (origin.id() == target.id()) {
                        continue;
                    }
                    int walk = arriveBy ? walkMinutes(fromLat, fromLon, origin) : walkMinutes(toLat, toLon, target);
                    for (Call c : calls.get(origin)) {
                        if (!c.pickup() || c.departure() == null) {
                            continue;
                        }
                        Call a = arrival(c, origin, target, arrivals.getOrDefault(c.trip(), List.of()), rideTimes);
                        if (a == null || arriveBy && a.arrival() > offset + WINDOW) {
                            continue;
                        }
                        LocalDateTime boardAt = day.atStartOfDay().plusSeconds(c.departure());
                        LocalDateTime alightAt = day.atStartOfDay().plusSeconds(a.arrival());
                        Ride ride = new Ride(mode(c.routeType()), c.line(), c.headsign(),
                                arriveBy ? boardAt.minusMinutes(walk) : boardAt, origin.name(), boardAt, target.name(), alightAt,
                                arriveBy ? alightAt : alightAt.plusMinutes(walk), walk);
                        if (!c.serviceDate().equals(day)) {
                            compared = c.serviceDate();
                        }
                        // Dieselbe Fahrt über mehrere Haltestellen: die mit der kürzesten Zeit unterwegs
                        best.merge(vehicle(c, calls.get(origin)), ride, DirectRideService::shorter);
                    }
                }
            }
        }
        if (best.isEmpty()) {
            return result("NONE_IN_WINDOW", start, end, null, List.of());
        }
        Comparator<Ride> order = arriveBy
                ? Comparator.comparing(Ride::leaveAt).reversed().thenComparing(Ride::arriveAt)
                : Comparator.comparing(Ride::arriveAt).thenComparing(Comparator.comparing(Ride::leaveAt).reversed());
        List<Ride> rides = best.values().stream().sorted(order).limit(MAX_RIDES).toList();
        return result("OK", start, end, compared, rides);
    }

    /**
     * Ankunft derselben Fahrt. Taktfahrten tragen für jede Abfahrt dieselbe Kennung; kommen mehrere Ankünfte in Frage,
     * entscheidet die Fahrzeit aus dem Fahrplan der Fahrt.
     */
    private Call arrival(Call c, Stop origin, Stop target, List<Call> arrivals, Map<String, Integer> rideTimes) {
        List<Call> after = arrivals.stream().filter(x -> x.serviceDate().equals(c.serviceDate())
                && x.arrival() > c.departure() && x.arrival() - c.departure() <= MAX_RIDE).toList();
        if (after.isEmpty() || arrivals.size() == 1) {
            return after.isEmpty() ? null : after.getFirst();
        }
        String key = c.trip() + ":" + origin.id() + ":" + target.id();
        if (!rideTimes.containsKey(key)) {
            use();
            rideTimes.put(key, client.rideSeconds(c.route(), c.trip(), origin.id(), target.id()));
        }
        Integer ride = rideTimes.get(key);
        return ride == null ? null
                : after.stream().filter(x -> Math.abs(x.arrival() - c.departure() - ride) <= 60).findFirst().orElse(null);
    }

    /** Taktfahrten auseinanderhalten: Sie stehen mit derselben Kennung mehrfach an einer Haltestelle. */
    private static String vehicle(Call call, List<Call> atStop) {
        long earlier = atStop.stream().filter(x -> x.trip() == call.trip() && x.serviceDate().equals(call.serviceDate())
                && x.departure() != null && x.departure() < call.departure()).count();
        return call.trip() + "/" + call.serviceDate() + "#" + earlier;
    }

    private static Ride shorter(Ride a, Ride b) {
        return Duration.between(b.leaveAt(), b.arriveAt()).compareTo(Duration.between(a.leaveAt(), a.arriveAt())) < 0 ? b : a;
    }

    /** Fahrten nach Mitternacht stehen im Fahrplan oft noch unter dem Vortag (25:10 Uhr). */
    private static List<LocalDate> days(LocalDateTime start) {
        LocalDate day = start.toLocalDate();
        return start.getHour() < 4 ? List.of(day.minusDays(1), day) : List.of(day);
    }

    private static Set<Long> routes(List<Stop> stops) {
        return stops.stream().flatMap(s -> s.routes().stream()).collect(Collectors.toCollection(HashSet::new));
    }

    /** Je Linie die zwei nächsten Haltestellen (meist eine je Richtung), zusammen höchstens {@link #STOPS_PER_SIDE}. */
    private static List<Stop> nearest(List<Stop> stops, Set<Long> shared) {
        Map<Long, Integer> taken = new HashMap<>();
        List<Stop> out = new ArrayList<>();
        for (Stop s : stops) { // nächste zuerst
            boolean useful = false;
            for (long r : s.routes()) {
                if (shared.contains(r) && taken.merge(r, 1, Integer::sum) <= 2) {
                    useful = true;
                }
            }
            if (useful && out.size() < STOPS_PER_SIDE) {
                out.add(s);
            }
        }
        return out;
    }

    private static int walkMinutes(double lat, double lon, Stop stop) {
        double meters = Geo.distanceMeters(lat, lon, stop.lat(), stop.lon()) * TransferService.DETOUR;
        return (int) Math.max(1, Math.ceil(meters / TransferService.WALK_M_PER_MIN));
    }

    /** GTFS-Verkehrsmittel, auch die erweiterten Werte (z. B. 700 = Bus). */
    static String mode(int type) {
        return switch (type) {
            case 0, 5 -> "TRAM";
            case 1 -> "METRO";
            case 2, 12 -> "RAIL";
            case 3, 11 -> "BUS";
            case 4 -> "FERRY";
            default -> type >= 100 && type < 200 ? "RAIL" : type >= 200 && type < 300 || type >= 700 && type < 900 ? "BUS"
                    : type >= 400 && type < 500 ? "METRO" : type >= 900 && type < 1000 ? "TRAM"
                    : type >= 1000 && type < 1100 || type == 1200 ? "FERRY" : "OTHER";
        };
    }

    private void use() {
        if (!quota.tryUse(YearMonth.now(clock.withZone(ZoneOffset.UTC)).toString(), monthlyLimit)) {
            throw new QuotaUsedUp();
        }
    }

    private DirectRides result(String status, LocalDateTime start, LocalDateTime end, LocalDate compared, List<Ride> rides) {
        return new DirectRides(status, start, end, compared, clock.instant(), rides);
    }

    private static void validate(double lat, double lon) {
        if (!(lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180)) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
    }
}
