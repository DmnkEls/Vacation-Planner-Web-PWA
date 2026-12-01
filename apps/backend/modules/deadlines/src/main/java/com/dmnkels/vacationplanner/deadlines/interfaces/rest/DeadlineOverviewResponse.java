package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview.TripDeadlinesGroup;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Fristen über alle Reisen des Nutzers, nach Reise gebündelt und nach Datum sortiert; die Reise mit der frühesten
 * offenen Frist steht vorne. {@code editable} sagt, ob der Nutzer dort Häkchen setzen darf (OWNER/EDITOR).
 */
public record DeadlineOverviewResponse(LocalDate today, List<TripDeadlinesResponse> trips) {

    /** Die Fristen einer Reise. */
    public record TripDeadlinesResponse(UUID tripId, boolean editable, List<DeadlineResponse> deadlines) {
    }

    public static DeadlineOverviewResponse from(DeadlineOverview overview) {
        return new DeadlineOverviewResponse(overview.today(), overview.trips().stream()
                .map(DeadlineOverviewResponse::fromGroup).toList());
    }

    private static TripDeadlinesResponse fromGroup(TripDeadlinesGroup group) {
        return new TripDeadlinesResponse(group.tripId(), group.editable(),
                group.deadlines().stream().map(DeadlineResponse::from).toList());
    }
}
