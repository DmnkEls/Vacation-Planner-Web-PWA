package com.dmnkels.vacationplanner.activities.domain;

/** Buchungsstatus einer Aktivität (#23): offen, gebucht oder bezahlt. Jeder Wechsel ist erlaubt. */
public enum BookingStatus {
    OPEN("offen"),
    BOOKED("gebucht"),
    PAID("bezahlt");

    private final String label;

    BookingStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
