package com.dmnkels.vacationplanner.integrations.holiday;

import java.time.LocalDate;

/** Ein gesetzlicher Feiertag (#17). */
public record HolidayResponse(LocalDate date, String name) {
}
