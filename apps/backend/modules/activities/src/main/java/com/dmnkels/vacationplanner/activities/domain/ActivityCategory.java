package com.dmnkels.vacationplanner.activities.domain;

/** Kategorie einer Aktivität (#23). Die Label stehen so in der Oberfläche. */
public enum ActivityCategory {
    EXCURSION("Ausflug"),
    SIGHTSEEING("Sehenswürdigkeit"),
    TOUR("Tour"),
    FOOD("Essen & Trinken"),
    CULTURE("Kultur"),
    NATURE("Natur"),
    SPORT("Sport"),
    OTHER("Sonstiges");

    private final String label;

    ActivityCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
