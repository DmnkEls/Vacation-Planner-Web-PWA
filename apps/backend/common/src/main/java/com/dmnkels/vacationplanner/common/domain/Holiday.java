package com.dmnkels.vacationplanner.common.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Ein Feiertag, wie ihn der Port {@link Holidays} liefert: Tag und Name, z. B. „2027-05-06 – Christi Himmelfahrt“.
 */
public record Holiday(LocalDate date, String name) {

    public Holiday {
        Objects.requireNonNull(date, "date");
    }
}
