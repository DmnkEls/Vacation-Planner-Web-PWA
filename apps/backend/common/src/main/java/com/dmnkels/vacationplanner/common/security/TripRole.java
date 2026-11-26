package com.dmnkels.vacationplanner.common.security;

/** Rolle eines Nutzers innerhalb eines Trips. Rechte siehe ADR-0007. */
public enum TripRole {
    OWNER,
    EDITOR,
    VIEWER;

    /** OWNER und EDITOR dürfen Inhalte ändern. */
    public boolean canEdit() {
        return this != VIEWER;
    }
}
