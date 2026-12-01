package com.dmnkels.vacationplanner.accommodation.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccommodationOptionTest {

    @Test
    void rejectsBlankNamesAndUnrealisticCoordinates() {
        assertThatThrownBy(() -> option("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> option("Fjordhus", new BigDecimal("95"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Breitengrad");
        assertThatThrownBy(() -> option("Fjordhus", null, new BigDecimal("200")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Längengrad");
        assertThatThrownBy(() -> option("Fjordhus", null, null, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Position");
    }

    @Test
    void defaultsToWatchingWithoutBoardAndChangesStatus() {
        AccommodationOption option = option("Fjordhus", new BigDecimal("60.39"), new BigDecimal("5.32"));
        assertThat(option.board()).isEqualTo(Board.NONE);
        assertThat(option.status()).isEqualTo(OptionStatus.WATCHING);
        assertThat(option.isBooked()).isFalse();

        AccommodationOption booked = option.withStatus(OptionStatus.BOOKED);
        assertThat(booked.isBooked()).isTrue();
        assertThat(booked.name()).isEqualTo("Fjordhus");
        assertThat(booked.createdAt()).isEqualTo(Instant.EPOCH);
        assertThat(booked.position()).isEqualTo(1);
        assertThat(option.atPosition(3).position()).isEqualTo(3);
        assertThat(option.stay()).isSameAs(StayDetails.NONE);
    }

    private static AccommodationOption option(String name, BigDecimal lat, BigDecimal lng) {
        return option(name, lat, lng, 1);
    }

    private static AccommodationOption option(String name, BigDecimal lat, BigDecimal lng, int position) {
        return new AccommodationOption(UUID.randomUUID(), UUID.randomUUID(), name, "Bergen", lat, lng, null,
                null, null, null, null, null, null, position, null, Instant.EPOCH);
    }
}
