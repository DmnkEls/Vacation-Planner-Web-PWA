package com.dmnkels.vacationplanner.leave.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port für die selbst eingetragenen Tage einer Person (#33). Alles ist je Nutzer – niemand sonst sieht sie. */
public interface LeaveEntryRepository {

    Optional<LeaveEntry> find(UUID userId, LocalDate date);

    Optional<LeaveEntry> find(UUID id, UUID userId);

    /** Einträge der Person im Zeitraum (einschließlich), aufsteigend nach Datum. */
    List<LeaveEntry> findByUser(UUID userId, LocalDate from, LocalDate to);

    LeaveEntry save(LeaveEntry entry);

    /** Löscht den Eintrag, wenn er der Person gehört; false, wenn es ihn für sie nicht gibt. */
    boolean delete(UUID id, UUID userId);
}
