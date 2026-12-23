package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt die Aktivitäten eines gelöschten Trips (idempotent). */
@Component("activitiesTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final ActivityService service;
    private final ActivityDoneService done;
    private final ActivityReminderService reminders;

    public TripDeletedHandler(ActivityService service, ActivityDoneService done, ActivityReminderService reminders) {
        this.service = service;
        this.done = done;
        this.reminders = reminders;
    }

    @Override
    public String consumerName() {
        return "activities.trip-deleted";
    }

    @Override
    public String eventType() {
        return "TripDeleted";
    }

    @Override
    public void handle(EventEnvelope event) {
        service.deleteByTrip(event.aggregateId());
        done.deleteByTrip(event.aggregateId());
        reminders.deleteByTrip(event.aggregateId());
    }
}
