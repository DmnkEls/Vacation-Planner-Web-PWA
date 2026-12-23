package com.dmnkels.vacationplanner.integrations.routing;

import java.util.List;

/**
 * Autofahrt zwischen zwei Orten. Die Fahrzeit gilt ohne Verkehr und ohne Pausen.
 *
 * @param meters  Straßenkilometer in Metern, bei {@code LINE} die Luftlinie
 * @param minutes reine Fahrzeit; leer bei {@code LINE}, denn aus der Luftlinie wäre sie erfunden
 * @param source  OSRM, VALHALLA oder LINE (kein Dienst kennt gerade eine Straßenroute)
 * @param line    Verlauf für die Karte, bei {@code LINE} nur Start und Ziel
 */
public record DrivingRoute(int meters, Integer minutes, String source, List<RoutePoint> line) {

    /** Punkt der Strecke (WGS 84). */
    public record RoutePoint(double lat, double lon) {
    }
}
