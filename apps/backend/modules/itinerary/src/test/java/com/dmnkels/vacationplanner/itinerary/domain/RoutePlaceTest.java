package com.dmnkels.vacationplanner.itinerary.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoutePlaceTest {

    @Test
    void codesAreNormalisedToUpperCase() {
        RoutePlace place = new RoutePlace(" ham ", "Hamburg", null, null, null, false);

        assertThat(place.code()).isEqualTo("HAM");
        assertThat(place.name()).isEqualTo("Hamburg");
        assertThat(place.city()).isNull();
        assertThat(place.resolved()).isFalse();
    }

    @Test
    void blankFieldsBecomeNull() {
        RoutePlace place = new RoutePlace("", "  ", "Hamburg   ", null, null, false);

        assertThat(place.code()).isNull();
        assertThat(place.name()).isNull();
        assertThat(place.city()).isEqualTo("Hamburg");
        assertThat(place.displayName()).isNull();
        assertThat(place.isNamed()).isFalse();
    }

    @Test
    void codesHaveExactlyThreeLetters() {
        assertThatThrownBy(() -> new RoutePlace("HAMBURG", null, null, null, null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ein Flughafencode hat 3 Buchstaben, z. B. HAM.");
        assertThatThrownBy(() -> new RoutePlace("H1", null, null, null, null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void coordinatesAreChecked() {
        assertThatThrownBy(() -> new RoutePlace(null, "X", null, new BigDecimal("91"), null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Der Breitengrad muss zwischen -90 und 90 liegen.");
        assertThatThrownBy(() -> new RoutePlace(null, "X", null, null, new BigDecimal("-181"), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Der Längengrad muss zwischen -180 und 180 liegen.");
    }

    @Test
    void unknownCodesFallBackToTheCodeAsName() {
        RoutePlace unknown = new RoutePlace("XYZ", null, null, null, null, false);
        RoutePlace named = new RoutePlace("XYZ", "Flugplatz X", null, null, null, false);

        assertThat(unknown.withCodeAsName().name()).isEqualTo("XYZ");
        assertThat(unknown.withCodeAsName().resolved()).isFalse();
        assertThat(named.withCodeAsName()).isSameAs(named);
        assertThat(unknown.displayName()).isEqualTo("XYZ");
    }

    @Test
    void namedPlacesHaveNoCode() {
        RoutePlace hbf = RoutePlace.named("Hamburg Hbf", "Hamburg");

        assertThat(hbf.code()).isNull();
        assertThat(hbf.displayName()).isEqualTo("Hamburg Hbf");
        assertThat(hbf.isNamed()).isTrue();
    }
}
