package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.restaurants.Geo;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Transfers zwischen Ankunftsort und Unterkunft (#212), v1 ohne Fahrplan- und Preisdaten. Die Zeiten kommen aus der
 * Luftlinie und einem Umwegfaktor; was fehlt, sagt der Hinweis ehrlich. Preise werden erst angezeigt, wenn es dafür
 * eine genannte Quelle gibt (GTFS-Fahrpläne und Preisspannen sind der nächste Schritt).
 */
@Service
public class TransferService {

    /** Umwegfaktor Luftlinie → Straße, grob für Städte. */
    static final double DETOUR = 1.3;
    static final double WALK_M_PER_MIN = 75;
    static final double TAXI_KMH = 25;
    static final double TRANSIT_KMH = 18;
    static final int TRANSIT_WAIT_MIN = 10;
    static final int WALK_MAX_M = 3000;

    public List<TransferOption> options(double fromLat, double fromLon, double toLat, double toLon) {
        validate(fromLat, fromLon);
        validate(toLat, toLon);
        int meters = Geo.distanceMeters(fromLat, fromLon, toLat, toLon);
        double road = meters * DETOUR;
        String maps = String.format(Locale.ROOT,
                "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f", fromLat, fromLon, toLat, toLon);
        List<TransferOption> out = new ArrayList<>();
        if (meters <= WALK_MAX_M) {
            out.add(new TransferOption("WALK", (int) Math.max(1, Math.round(road / WALK_M_PER_MIN)), meters,
                    "Zu Fuß, Gepäck und Gelände nicht berücksichtigt.", maps + "&travelmode=walking"));
        }
        out.add(new TransferOption("TAXI", (int) Math.max(5, Math.round(road / (TAXI_KMH * 1000) * 60)), meters,
                "Fahrzeit ohne Wartezeit. Der Preis ist nicht hinterlegt – bitte vor Ort oder beim Anbieter prüfen.",
                maps + "&travelmode=driving"));
        out.add(new TransferOption("TRANSIT", (int) Math.round(road / (TRANSIT_KMH * 1000) * 60) + TRANSIT_WAIT_MIN, meters,
                "Grobe Schätzung ohne Fahrplan. Verbindung und Fahrpreis in der Verkehrsauskunft prüfen.",
                maps + "&travelmode=transit"));
        return List.copyOf(out);
    }

    private static void validate(double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Ungültige Koordinaten (lat -90..90, lon -180..180).");
        }
    }
}
