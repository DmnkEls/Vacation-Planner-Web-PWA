package com.dmnkels.vacationplanner.integrations.restaurants;

/** Ermittelt die Zeitzone am Ort einer Unterkunft (IANA-Name, z. B. {@code Europe/Lisbon}) – oder {@code null}. */
public interface TimeZoneLookup {

    String zoneFor(double lat, double lon);
}
