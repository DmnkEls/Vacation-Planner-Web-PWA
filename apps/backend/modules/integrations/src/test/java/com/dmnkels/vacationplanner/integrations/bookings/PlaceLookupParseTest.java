package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceLookupParseTest {

    @Test
    void nimmtOrtUndKoordinatenAusDemErstenTreffer() {
        String body = """
                {"features":[{"geometry":{"coordinates":[-8.4677,37.0956]},
                 "properties":{"city":"Carvoeiro","country":"Portugal"}}]}
                """;

        var place = PlaceLookup.parse(JsonMapper.builder().build(), body).orElseThrow();

        assertThat(place.name()).isEqualTo("Carvoeiro, Portugal");
        assertThat(place.latitude()).isEqualByComparingTo("37.0956");
        assertThat(place.longitude()).isEqualByComparingTo("-8.4677");
    }

    @Test
    void ohneTrefferBleibtEsLeer() {
        assertThat(PlaceLookup.parse(JsonMapper.builder().build(), "{\"features\":[]}")).isEmpty();
        assertThat(PlaceLookup.parse(JsonMapper.builder().build(), null)).isEmpty();
    }
}
