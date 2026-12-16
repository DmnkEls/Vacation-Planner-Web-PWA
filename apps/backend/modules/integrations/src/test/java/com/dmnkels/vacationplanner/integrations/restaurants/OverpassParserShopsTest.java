package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class OverpassParserShopsTest {

    private final ObjectMapper json = JsonMapper.builder().build();
    private final OverpassParser parser = new OverpassParser();

    @Test
    void keepsSupermarketsAndConvenienceStoresWithNameAndSkipsOthers() throws Exception {
        String raw = """
                {"elements":[
                  {"type":"node","id":1,"lat":38.7170,"lon":-9.1390,"tags":{"shop":"supermarket","name":"Pingo Doce"}},
                  {"type":"way","id":2,"center":{"lat":38.7180,"lon":-9.1400},"tags":{"shop":"convenience","name":"Mini Mercado"}},
                  {"type":"node","id":3,"lat":38.7175,"lon":-9.1395,"tags":{"shop":"bakery","name":"Bäckerei"}},
                  {"type":"node","id":4,"lat":38.7176,"lon":-9.1396,"tags":{"shop":"supermarket"}}
                ]}
                """;

        var places = parser.parseShops(json.readTree(raw), 38.7167, -9.1333);

        assertThat(places).extracting(Place::name).containsExactly("Pingo Doce", "Mini Mercado");
        assertThat(places).extracting(Place::amenity).containsExactly("supermarket", "convenience");
        assertThat(places.get(1).latitude()).isEqualTo(38.7180);
    }

    @Test
    void shopQueryIsFilteredToFoodShops() {
        assertThat(HttpOverpassClient.SHOP_QUERY).contains("supermarket|convenience").contains("[\"name\"]");
    }
}
