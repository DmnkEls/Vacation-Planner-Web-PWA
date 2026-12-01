package com.dmnkels.vacationplanner.deadlines.interfaces.rest;

import jakarta.validation.constraints.NotNull;

/** Häkchen einer Frist setzen ({@code done = true}) oder nehmen ({@code false}). */
public record DoneRequest(@NotNull(message = "done darf nicht leer sein.") Boolean done) {
}
