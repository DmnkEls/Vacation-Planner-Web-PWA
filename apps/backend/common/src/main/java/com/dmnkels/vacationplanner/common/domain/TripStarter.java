package com.dmnkels.vacationplanner.common.domain;

import java.util.UUID;

/**
 * Port: was beim Anlegen einer Reise von Anfang an dazugehört – zum Beispiel die Standard-Packlisten
 * des Organisators (#50). Implementierungen kommen aus den Fachmodulen, ohne dass sie das Modul
 * {@code trips} kennen (ADR-0002), und laufen in der Transaktion des Anlegens: Scheitert eine, wird
 * die Reise nicht angelegt (ADR-0008, wie beim synchronen Owner).
 *
 * <p>Im Unterschied zum Event {@code TripCreated}, das erst nach dem Commit über das Outbox-Relay
 * ankommt, ist die Reise direkt nach der Antwort vollständig.
 */
public interface TripStarter {

    void onStart(UUID tripId, UUID organizerId);
}
