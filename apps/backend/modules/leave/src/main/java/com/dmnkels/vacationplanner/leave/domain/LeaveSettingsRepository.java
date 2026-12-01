package com.dmnkels.vacationplanner.leave.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Port für die Einstellungen je Person und Jahr (#33). Fehlt eine Zeile, rechnet der Dienst mit dem Standard
 * ({@link LeaveSettings#defaults}) – gespeichert wird erst, wenn die Person etwas festlegt.
 */
public interface LeaveSettingsRepository {

    Optional<LeaveSettings> find(UUID userId, int year);

    void save(LeaveSettings settings);
}
