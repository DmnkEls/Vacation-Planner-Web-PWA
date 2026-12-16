package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Schlüssel der verschickten Erinnerungen: Er verhindert doppelte Mails. Gleich sind zwei Schlüssel nur,
 * wenn alle fünf Teile übereinstimmen – sonst bliebe eine Erinnerung aus oder käme doppelt.
 */
class ReminderSentKeyTest {

    static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final UUID REF = UUID.fromString("00000000-0000-0000-0000-000000000002");
    static final LocalDate DUE = LocalDate.of(2027, 3, 1);

    static ReminderSentKey key() {
        return new ReminderSentKey(TRIP, "ACCOMMODATION_CANCELLATION", REF, DUE, 7);
    }

    @Test
    void gleicheTeileErgebenDenselbenSchluessel() {
        assertThat(key()).isEqualTo(key()).hasSameHashCodeAs(key());
        ReminderSentKey same = key();
        assertThat(same).isEqualTo(same);

        Set<ReminderSentKey> sent = new HashSet<>(Set.of(key()));
        assertThat(sent.add(key())).isFalse();
    }

    @Test
    void jederTeilUnterscheidet() {
        ReminderSentKey base = key();

        assertThat(base).isNotEqualTo(new ReminderSentKey(UUID.randomUUID(), "ACCOMMODATION_CANCELLATION", REF, DUE, 7))
                .isNotEqualTo(new ReminderSentKey(TRIP, "ROUTE_BOARDING", REF, DUE, 7))
                .isNotEqualTo(new ReminderSentKey(TRIP, "ACCOMMODATION_CANCELLATION", UUID.randomUUID(), DUE, 7))
                .isNotEqualTo(new ReminderSentKey(TRIP, "ACCOMMODATION_CANCELLATION", REF, DUE.plusDays(1), 7))
                .isNotEqualTo(new ReminderSentKey(TRIP, "ACCOMMODATION_CANCELLATION", REF, DUE, 1))
                .isNotEqualTo(null)
                .isNotEqualTo("kein Schlüssel");
    }

    @Test
    void setterBefuellenDenLeerenSchluesselWieJpa() {
        ReminderSentKey filled = new ReminderSentKey();
        filled.setTripId(TRIP);
        filled.setKind("ACCOMMODATION_CANCELLATION");
        filled.setReferenceId(REF);
        filled.setDueOn(DUE);
        filled.setLeadDays(7);

        assertThat(filled).isEqualTo(key());
        assertThat(filled.getTripId()).isEqualTo(TRIP);
        assertThat(filled.getKind()).isEqualTo("ACCOMMODATION_CANCELLATION");
        assertThat(filled.getReferenceId()).isEqualTo(REF);
        assertThat(filled.getDueOn()).isEqualTo(DUE);
        assertThat(filled.getLeadDays()).isEqualTo(7);
    }
}
