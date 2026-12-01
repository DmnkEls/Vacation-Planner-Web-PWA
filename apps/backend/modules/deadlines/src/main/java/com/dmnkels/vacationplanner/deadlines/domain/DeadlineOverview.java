package com.dmnkels.vacationplanner.deadlines.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Fristen aller Reisen eines Nutzers (#22), nach Reise gebündelt: jede Gruppe sagt, ob er dort Häkchen setzen und
 * die Erinnerung einstellen darf (OWNER/EDITOR) – die Übersicht braucht dafür keinen zweiten Aufruf je Reise.
 */
public record DeadlineOverview(LocalDate today, List<TripDeadlinesGroup> trips) {

    /** Die Fristen einer Reise; {@code editable} = OWNER oder EDITOR. */
    public record TripDeadlinesGroup(UUID tripId, boolean editable, List<Deadline> deadlines) {
    }
}
