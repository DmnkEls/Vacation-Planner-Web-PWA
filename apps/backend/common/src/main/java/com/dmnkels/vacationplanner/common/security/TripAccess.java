package com.dmnkels.vacationplanner.common.security;

import com.dmnkels.vacationplanner.common.error.ForbiddenOperationException;
import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.Optional;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Port für die Autorisierung pro Trip (ADR-0007). Implementiert vom Modul
 * {@code collaboration}; alle anderen Module hängen nur an diesem Port.
 *
 * <p>Konvention gegen Informationslecks: Wer einen Trip gar nicht sehen darf, bekommt
 * 404 (nicht 403) – die Existenz fremder Trips bleibt verborgen.
 */
public interface TripAccess {

    /** Rolle des Nutzers im Trip; leer, wenn er kein Teilnehmer ist. */
    Optional<TripRole> roleOf(UUID tripId, UUID userId);

    /** Alle Trips, an denen der Nutzer teilnimmt. */
    Set<UUID> tripIdsOf(UUID userId);
    /**
     * Alle Teilnehmer einer Reise (Organisator zuerst, dann in der Reihenfolge des Beitritts) – die Personen, auf die
     * gleichmäßige Kosten verteilt werden (#27). Ohne Umsetzung leer.
     */
    default List<UUID> participantIdsOf(UUID tripId) {
        return List.of();
    }

    /** Legt den Organisator als OWNER an – in der Transaktion des Aufrufers. */
    void grantOwner(UUID tripId, UUID userId);

    default TripRole requireView(UUID tripId, UUID userId) {
        return roleOf(tripId, userId).orElseThrow(() -> new NotFoundException("Trip nicht gefunden: " + tripId));
    }

    default TripRole requireEdit(UUID tripId, UUID userId) {
        TripRole role = requireView(tripId, userId);
        if (!role.canEdit()) {
            throw new ForbiddenOperationException("Für diese Aktion ist die Rolle EDITOR oder OWNER nötig.");
        }
        return role;
    }

    default TripRole requireOwner(UUID tripId, UUID userId) {
        TripRole role = requireView(tripId, userId);
        if (role != TripRole.OWNER) {
            throw new ForbiddenOperationException("Für diese Aktion ist die Rolle OWNER nötig.");
        }
        return role;
    }
}
