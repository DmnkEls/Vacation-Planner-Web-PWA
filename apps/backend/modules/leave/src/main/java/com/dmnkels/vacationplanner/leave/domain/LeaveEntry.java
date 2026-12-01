package com.dmnkels.vacationplanner.leave.domain;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Ein selbst eingetragener Tag (#33): ein Urlaubstag ohne Reise oder ein Sperrtag, an dem kein Urlaub genommen
 * werden soll. Je Person und Tag gibt es höchstens einen Eintrag.
 */
public record LeaveEntry(UUID id, UUID userId, LocalDate date, LeaveKind kind, String note) {

    public LeaveEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(kind, "kind");
    }
}
