package com.dmnkels.vacationplanner.deadlines.domain;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

/** Es gibt in dieser Reise keinen fachlichen Eintrag, auf den die Frist zeigt. */
public class DeadlineNotFoundException extends NotFoundException {
    public DeadlineNotFoundException(DeadlineRef ref) {
        super("Frist nicht gefunden: " + ref.kind() + " " + ref.referenceId());
    }
}
