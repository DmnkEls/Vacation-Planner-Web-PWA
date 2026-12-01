package com.dmnkels.vacationplanner.integrations.restaurants;

/** Entfernung zwischen zwei Koordinaten (Luftlinie) – die übliche Kugel-Näherung, für Umkreise bis wenige Kilometer. */
public final class Geo {

    private static final double EARTH_RADIUS_M = 6_371_000.0;

    private Geo() {
    }

    /** Luftlinie in Metern (gerundet). */
    public static int distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return (int) Math.round(2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
    }
}
