package com.dmnkels.vacationplanner.accommodation.domain;

/** Stand einer Unterkunfts-Option beim Vergleichen; „gebucht“ macht sie zur Unterkunft der Reise. */
public enum OptionStatus {
    /** Im Blick: erste Auswahl, noch nicht bewertet. */
    WATCHING,
    FAVORITE,
    DISCARDED,
    BOOKED
}
