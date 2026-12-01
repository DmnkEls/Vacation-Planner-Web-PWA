package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Kontingent und Arbeitswoche einer Person für ein Jahr (Tabelle {@code leave_settings}, #33). */
@Entity
@Table(name = "leave_settings", schema = "leave")
@IdClass(LeaveSettingsEntity.Key.class)
public class LeaveSettingsEntity {

    @Id
    private UUID userId;

    @Id
    private int year;

    private int allowanceDays;

    /** ISO-Wochentage, kommasepariert („1,2,3,4,5“ = Montag bis Freitag). */
    private String workingDays;

    private String subdivision;

    public LeaveSettingsEntity() {
    }

    public LeaveSettingsEntity(UUID userId, int year, int allowanceDays, String workingDays, String subdivision) {
        this.userId = userId;
        this.year = year;
        this.allowanceDays = allowanceDays;
        this.workingDays = workingDays;
        this.subdivision = subdivision;
    }

    public UUID getUserId() { return userId; }
    public int getYear() { return year; }
    public int getAllowanceDays() { return allowanceDays; }
    public String getWorkingDays() { return workingDays; }
    public String getSubdivision() { return subdivision; }

    public void setAllowanceDays(int allowanceDays) { this.allowanceDays = allowanceDays; }
    public void setWorkingDays(String workingDays) { this.workingDays = workingDays; }
    public void setSubdivision(String subdivision) { this.subdivision = subdivision; }

    public static class Key implements Serializable {
        private UUID userId;
        private int year;

        public Key() {
        }

        public Key(UUID userId, int year) {
            this.userId = userId;
            this.year = year;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Key key)) {
                return false;
            }
            return year == key.year && Objects.equals(userId, key.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, year);
        }
    }
}
