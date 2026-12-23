package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.Outages;
import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import com.dmnkels.vacationplanner.integrations.transfers.DirectRides.Ride;
import com.dmnkels.vacationplanner.integrations.transfers.TransitlandClient.Call;
import com.dmnkels.vacationplanner.integrations.transfers.TransitlandClient.Passage;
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
 * ablesen. Hinweg ab einer Uhrzeit, Rückweg bis zu einer Uhrzeit. Eine Suche braucht 2 Abfragen, wenn es keine Linie
 * gibt, sonst meist 5 bis 20; nachts mehr, weil Fahrten nach Mitternacht zum Vortag gehören können.
 */
@Service
public class DirectRideService {

    private static final Logger log = LoggerFactory.getLogger(DirectRideService.class);
    static final int WINDOW = 4 * 3600;
    /** So lange darf eine Fahrt dauern. */
    static final int MAX_RIDE = 2 * 3600;
    /** Große Flughäfen: Der Bahnhof liegt bis zu 4 km vom Mittelpunkt entfernt. So weit zählt nur, was nach Flughafen heißt. */
    static final int AIRPORT_RADIUS_M = 4_000;
    static final int AIRPORT_ANY_NAME_M = 800;
    static final int STATION_RADIUS_M = 700;
    static final int STAY_RADIUS_M = 900;
    static final int STOPS_PER_SIDE = 5;
    static final int MAX_RIDES = 3;
    /** So viele Fahrpläne einzelner Fahrten ruft eine Suche höchstens ab: zum Finden und danach zum Nachprüfen. */
    static final int MAX_TRIP_LOOKUPS = 10;
    static final int MAX_CHECKS = 5;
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
     * @param day   Tag der Reise, auf den sich die Zeiten beziehen; der Fahrplan kann von einem anderen Tag stammen
     * @param exact {@code false}, wenn die Fahrzeit von einer anderen Fahrt mit derselben Haltefolge stammt
     */
    private record Found(Ride ride, Call call, LocalDate day, boolean exact) {
        boolean comparedDay() {
            return !call.serviceDate().equals(day);
        }
    }

    /** Eine Suche: Orte, Richtung und die schon geladenen Fahrpläne einzelner Fahrten. */
    private final class Search {
        private final double stayLat;
        private final double stayLon;
        private final boolean arriveBy;
        private final LocalDateTime end;
        /** Haltestellen, an denen man aussteigen kann. */
        private final Map<Long, Stop> targets;
        private final Map<String, Found> best = new HashMap<>();
        private final Map<Long, List<Passage>> trips = new HashMap<>();

        Search(double stayLat, double stayLon, boolean arriveBy, LocalDateTime end, List<Stop> targets) {
            this.stayLat = stayLat;
            this.stayLon = stayLon;
            this.arriveBy = arriveBy;
            this.end = end;
            this.targets = targets.stream().collect(Collectors.toMap(Stop::id, s -> s, (a, b) -> a));
        }

        List<Passage> passages(Call c) {
            return trips.computeIfAbsent(c.trip(), k -> {
                use();
                return client.passages(c.route(), c.trip());
            });
        }

        /** Beste Fahrt mit {@code c} nach dem Fahrplan {@code trip}; {@code null}, wenn er das Ziel danach nicht erreicht. */
        Found along(Call c, LocalDate day, List<Passage> trip, boolean exact) {
            Found found = null;
            Integer start = null;
            for (Passage p : trip) {
                if (start == null) {
                    start = p.stop() == c.stop().id() ? p.departure() : null;
                } else if (targets.containsKey(p.stop()) && p.stop() != c.stop().id() && p.dropOff() && p.arrival() != null) {
                    Found next = found(c, day, targets.get(p.stop()), c.departure() + p.arrival() - start, exact);
                    found = found == null ? next : next == null ? found : shorter(found, next);
                }
            }
            return found;
        }

        /** {@code null}, wenn die Fahrt zu lange dauert oder zu spät ankommt. */
        Found found(Call c, LocalDate day, Stop alight, int arrival, boolean exact) {
            if (arrival <= c.departure() || arrival - c.departure() > MAX_RIDE) {
                return null;
            }
            int walk = walkMinutes(stayLat, stayLon, arriveBy ? c.stop() : alight);
            // Auf ganze Minuten: Abfahrt ab-, Ankunft aufgerundet, damit niemand zu spät kommt
            LocalDateTime boardAt = day.atStartOfDay().plusMinutes(c.departure() / 60);
            LocalDateTime alightAt = day.atStartOfDay().plusMinutes((arrival + 59) / 60);
            if (arriveBy && alightAt.isAfter(end)) {
                return null;
            }
            return new Found(new Ride(mode(c.routeType()), c.line(), c.headsign(),
                    arriveBy ? boardAt.minusMinutes(walk) : boardAt, c.stop().name(), boardAt, alight.name(), alightAt,
                    arriveBy ? alightAt : alightAt.plusMinutes(walk), walk), c, day, exact);
        }

        /** Dieselbe Fahrt über mehrere Haltestellen: die mit der kürzesten Zeit unterwegs. */
        void add(String vehicle, Found found) {
            if (found != null) {
                best.merge(vehicle, found, DirectRideService::shorter);
            }
        }

        /** Es gibt schon genug Fahrten, die besser sind als jede, die um {@code boardAt} oder danach (Rückweg: davor) abfährt. */
        boolean enough(LocalDateTime boardAt) {
            return best.values().stream().filter(f -> !f.comparedDay()).map(Found::ride)
                    .filter(r -> arriveBy ? r.leaveAt().isAfter(boardAt) : r.arriveAt().isBefore(boardAt))
                    .map(DirectRideService::sameRide).distinct().count() >= MAX_RIDES;
        }

        /** Beste zuerst, dieselbe Fahrt aus zwei Quellen nur einmal, Fahrzeiten am Fahrplan der Fahrt selbst nachgeprüft. */
        List<Found> ranked() {
            for (int checks = 0; ; checks++) {
                List<Found> top = top();
                Found open = top.stream().filter(f -> !f.exact()).findFirst().orElse(null);
                if (open == null) {
                    return top;
                }
                best.values().remove(open);
                if (checks < MAX_CHECKS) {
                    add("geprüft " + checks, along(open.call(), open.day(), passages(open.call()), true));
                }
            }
        }

        private List<Found> top() {
            // Ein Vergleichstag nur, wenn für den Reisetag selbst nichts da ist (veraltete zweite Quelle derselben Linie)
            boolean today = best.values().stream().anyMatch(f -> !f.comparedDay());
            Comparator<Ride> order = arriveBy
                    ? Comparator.comparing(Ride::leaveAt).reversed().thenComparing(Ride::arriveAt)
                    : Comparator.comparing(Ride::arriveAt).thenComparing(Comparator.comparing(Ride::leaveAt).reversed());
            Set<String> seen = new HashSet<>();
            return best.values().stream().filter(f -> !today || !f.comparedDay()).sorted(Comparator.comparing(Found::ride, order))
                    .filter(f -> seen.add(sameRide(f.ride()))).limit(MAX_RIDES).toList();
        }
    }

    /**
     * @param at       Ortszeit: frühester Einstieg (Hinweg) bzw. späteste Ankunft (Rückweg)
     * @param arriveBy {@code true} für den Weg zum Flughafen oder Bahnhof
     * @param airport  der Ankunfts- oder Abfahrtsort ist ein Flughafen, kein Bahnhof
     */
    public DirectRides find(double fromLat, double fromLon, double toLat, double toLon, LocalDateTime at,
                            boolean arriveBy, boolean airport) {
        validate(fromLat, fromLon);
        validate(toLat, toLon);
        LocalDateTime start = arriveBy ? at.minusSeconds(WINDOW) : at;
        LocalDateTime end = start.plusSeconds(WINDOW);
        if (!client.configured()) {
            return result("UNAVAILABLE", start, end, null, List.of());
        }
        String key = String.format(Locale.ROOT, "%.4f,%.4f;%.4f,%.4f;%s;%s;%s", fromLat, fromLon, toLat, toLon, at, arriveBy, airport);
        synchronized (this) { // eine Suche nach der anderen: schont Kontingent und Dienst, zwei Geräte fragen nicht doppelt
            Kept known = cache.get(key);
            if (known != null && clock.instant().isBefore(known.until())) {
                return known.rides();
            }
            DirectRides found;
            try {
                found = search(fromLat, fromLon, toLat, toLon, start, end, arriveBy, airport);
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
                               LocalDateTime start, LocalDateTime end, boolean arriveBy, boolean airport) {
        double stayLat = arriveBy ? fromLat : toLat;
        double stayLon = arriveBy ? fromLon : toLon;
        List<Stop> hub = hubStops(arriveBy ? toLat : fromLat, arriveBy ? toLon : fromLon, airport);
        if (hub.isEmpty()) {
            return result("NO_LINE", start, end, null, List.of());
        }
        use();
        List<Stop> stay = client.stops(stayLat, stayLon, STAY_RADIUS_M);
        Set<Long> shared = routes(hub);
        shared.retainAll(routes(stay));
        if (shared.isEmpty()) {
            return result("NO_LINE", start, end, null, List.of());
        }
        // Am Flughafen zählt die Haltestelle mit den meisten Linien (das Terminal), an der Unterkunft die nächste.
        List<Stop> hubStations = stations(hub, shared, airport);
        List<Stop> stayStations = stations(stay, shared, false);

        Search search = new Search(stayLat, stayLon, arriveBy, end, arriveBy ? hub : stay);
        for (LocalDate day : days(start)) {
            int offset = (int) Duration.between(day.atStartOfDay(), start).toSeconds();
            int boardFrom = Math.max(0, arriveBy ? offset - MAX_RIDE : offset);
            List<Call> departures = calls(arriveBy ? stayStations : hubStations, day, boardFrom, offset + WINDOW).stream()
                    .filter(c -> c.pickup() && c.departure() != null && shared.contains(c.route()))
                    .sorted(arriveBy ? Comparator.comparingInt(Call::departure).reversed() : Comparator.comparingInt(Call::departure)).toList();
            Map<Long, List<Call>> arrivals = calls(arriveBy ? hubStations : stayStations, day, Math.max(0, offset),
                    offset + WINDOW + (arriveBy ? 0 : MAX_RIDE)).stream()
                    .filter(c -> c.dropOff() && c.arrival() != null).collect(Collectors.groupingBy(Call::trip));
            for (Call c : departures) {
                arrivals.getOrDefault(c.trip(), List.of()).stream().collect(Collectors.groupingBy(a -> a.stop().id())).values().stream()
                        // Mehrmals an derselben Haltestelle: Taktfahrt mit einer Kennung für alle Abfahrten oder Ringlinie
                        .filter(atStop -> atStop.size() == 1).map(List::getFirst)
                        .filter(a -> a.stop().id() != c.stop().id() && a.serviceDate().equals(c.serviceDate()))
                        .forEach(a -> search.add(vehicle(c, departures), search.found(c, day, a.stop(), a.arrival(), true)));
            }
            followTrips(search, day, departures);
        }
        List<Found> found = search.ranked();
        if (found.isEmpty()) {
            return result("NONE_IN_WINDOW", start, end, null, List.of());
        }
        Found first = found.getFirst();
        return result("OK", start, end, first.comparedDay() ? first.call().serviceDate() : null, found.stream().map(Found::ride).toList());
    }

    /**
     * Fahrten, deren Ankunft noch fehlt: Sie enden am Ziel (den letzten Halt nennt die Abfahrtsliste nie), fahren im Takt
     * oder kommen dort gar nicht hin. Das sagt der Fahrplan einer Fahrt je Haltefolge.
     */
    private void followTrips(Search search, LocalDate day, List<Call> departures) {
        Map<Long, Call> samples = new HashMap<>();
        for (Call c : departures) { // beste zuerst
            String vehicle = vehicle(c, departures);
            if (search.best.containsKey(vehicle)) {
                continue;
            }
            if (search.enough(day.atStartOfDay().plusSeconds(c.departure()))) {
                return;
            }
            Call sample = samples.get(c.pattern());
            if (sample == null) {
                if (search.trips.size() >= MAX_TRIP_LOOKUPS) {
                    continue;
                }
                sample = c;
                samples.put(c.pattern(), c);
            }
            search.add(vehicle, search.along(c, day, search.passages(sample), sample.trip() == c.trip()));
        }
    }

    /** Zwei Quellen nennen denselben Zug oft verschieden („ICE“ und „78“), Verkehrsmittel und Abfahrt aber gleich. */
    private static String sameRide(Ride ride) {
        return ride.mode() + "@" + ride.boardAt();
    }

    private List<Stop> hubStops(double lat, double lon, boolean airport) {
        use();
        if (!airport) {
            return client.stops(lat, lon, STATION_RADIUS_M);
        }
        return client.stops(lat, lon, AIRPORT_RADIUS_M).stream()
                .filter(s -> s.airport() || Geo.distanceMeters(lat, lon, s.lat(), s.lon()) <= AIRPORT_ANY_NAME_M).toList();
    }

    private List<Call> calls(List<Stop> stations, LocalDate day, int from, int to) {
        List<Call> out = new ArrayList<>();
        for (Stop s : stations) {
            use();
            out.addAll(client.calls(s, day, from, to));
        }
        return out;
    }

    /** Taktfahrten auseinanderhalten: Sie stehen mit derselben Kennung mehrfach an einer Haltestelle. */
    private static String vehicle(Call call, List<Call> departures) {
        long earlier = departures.stream().filter(x -> x.trip() == call.trip() && x.stop().id() == call.stop().id() && x.serviceDate().equals(call.serviceDate())
                && x.departure() != null && x.departure() < call.departure()).count();
        return call.trip() + "/" + call.serviceDate() + "#" + earlier;
    }

    private static Found shorter(Found a, Found b) {
        return Duration.between(b.ride().leaveAt(), b.ride().arriveAt())
                .compareTo(Duration.between(a.ride().leaveAt(), a.ride().arriveAt())) < 0 ? b : a;
    }

    /** Fahrten nach Mitternacht stehen im Fahrplan oft noch unter dem Vortag (25:10 Uhr). */
    private static List<LocalDate> days(LocalDateTime start) {
        LocalDate day = start.toLocalDate();
        return start.getHour() < 4 ? List.of(day.minusDays(1), day) : List.of(day);
    }

    private static Set<Long> routes(List<Stop> stops) {
        return stops.stream().flatMap(s -> s.routes().stream()).collect(Collectors.toCollection(HashSet::new));
    }

    /**
     * Je Linie die zwei besten Stationen (bei Bussen meist eine je Richtung), zusammen höchstens {@link #STOPS_PER_SIDE}.
     * Von einer Station genügt eine Haltestelle: Die Abfrage liefert alle ihre Gleise.
     *
     * @param stops   nächste zuerst
     * @param busiest Stationen mit den meisten Linien zuerst statt der nächsten
     */
    private static List<Stop> stations(List<Stop> stops, Set<Long> shared, boolean busiest) {
        Map<Long, Set<Long>> lines = new LinkedHashMap<>();
        Map<Long, Stop> first = new HashMap<>();
        for (Stop s : stops) {
            Set<Long> own = new HashSet<>(s.routes());
            own.retainAll(shared);
            if (!own.isEmpty()) {
                lines.computeIfAbsent(s.station(), k -> new HashSet<>()).addAll(own);
                first.putIfAbsent(s.station(), s);
            }
        }
        List<Long> ranked = new ArrayList<>(lines.keySet());
        Comparator<Long> byLines = Comparator.comparingInt((Long k) -> lines.get(k).size()).reversed();
        if (busiest) {
            ranked.sort(byLines);
        }
        Map<Long, Integer> taken = new HashMap<>();
        List<Long> useful = new ArrayList<>();
        for (Long station : ranked) {
            boolean needed = false;
            for (long route : lines.get(station)) {
                needed |= taken.merge(route, 1, Integer::sum) <= 2;
            }
            if (needed) {
                useful.add(station);
            }
        }
        return useful.stream().sorted(byLines).limit(STOPS_PER_SIDE).map(first::get).toList();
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
