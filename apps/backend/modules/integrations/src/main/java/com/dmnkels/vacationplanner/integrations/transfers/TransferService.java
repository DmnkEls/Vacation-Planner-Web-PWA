package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute;
import com.dmnkels.vacationplanner.integrations.routing.RoutingService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Transfers zwischen Ankunftsort und Unterkunft (#212) als Schätzung; Direktfahrten aus dem Fahrplan liefert
 * {@link DirectRideService}. Das Taxi nimmt Strecke und Fahrzeit der Straßenroute. Ohne Route und für Bus oder Bahn
 * rechnet die Schätzung in der Stadt langsam und darüber hinaus schneller: Mit einem einzigen Stadttempo dauerten
 * 190 km im Taxi zehn Stunden. Preise gibt es nicht, weil keine Quelle sie nennt.
 */
@Service
public class TransferService {

    /** Umwegfaktor Luftlinie → Straße, grob für Städte. */
    static final double DETOUR = 1.3;
    static final double WALK_M_PER_MIN = 75;
    /** Bis hierher gilt das Stadttempo, für den Rest das Überlandtempo. */
    static final double CITY_M = 10_000;
    static final double TAXI_CITY_KMH = 25;
    static final double TAXI_KMH = 80;
    static final double TRANSIT_CITY_KMH = 18;
    static final double TRANSIT_KMH = 65;
    static final int TRANSIT_WAIT_MIN = 10;
    static final int WALK_MAX_M = 3000;

    private final RoutingService routing;

    public TransferService(RoutingService routing) {
        this.routing = routing;
    }

    public List<TransferOption> options(double fromLat, double fromLon, double toLat, double toLon) {
        validate(fromLat, fromLon);
        validate(toLat, toLon);
        int meters = Geo.distanceMeters(fromLat, fromLon, toLat, toLon);
        // Auf rund 100 m gerundet: Das Ziel ist die Unterkunft, für die Fahrzeit reicht das
        DrivingRoute route = routing.route(coarse(fromLat), coarse(fromLon), coarse(toLat), coarse(toLon));
        boolean routed = route.minutes() != null;
        double road = routed ? route.meters() : meters * DETOUR;
        String maps = String.format(Locale.ROOT,
                "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f", fromLat, fromLon, toLat, toLon);
        List<TransferOption> out = new ArrayList<>();
        if (meters <= WALK_MAX_M) {
            out.add(new TransferOption("WALK", (int) Math.max(1, Math.round(meters * DETOUR / WALK_M_PER_MIN)), meters,
                    "Zu Fuß, Gepäck und Gelände nicht berücksichtigt.", maps + "&travelmode=walking"));
        }
        out.add(new TransferOption("TAXI", Math.max(5, routed ? route.minutes() : minutes(road, TAXI_CITY_KMH, TAXI_KMH)), meters,
                "Fahrzeit ohne Verkehr und Wartezeit. Der Preis ist nicht hinterlegt – bitte vor Ort oder beim Anbieter prüfen.",
                maps + "&travelmode=driving"));
        out.add(new TransferOption("TRANSIT", minutes(road, TRANSIT_CITY_KMH, TRANSIT_KMH) + TRANSIT_WAIT_MIN, meters,
                "Grobe Schätzung ohne Fahrplan. Verbindung und Fahrpreis in der Verkehrsauskunft prüfen.",
                maps + "&travelmode=transit"));
        return List.copyOf(out);
    }

    private static int minutes(double road, double cityKmh, double kmh) {
        double city = Math.min(road, CITY_M);
        return (int) Math.round((city / cityKmh + (road - city) / kmh) / 1000 * 60);
    }

    private static double coarse(double coordinate) {
        return Math.round(coordinate * 1000) / 1000.0;
    }

    private static void validate(double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
    }
}
