package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Aus einer Overpass-Antwort wird die Trefferliste: benannt, mit Koordinaten, nach Entfernung. */
class OverpassParserTest {

    private final OverpassParser parser = new OverpassParser();
    private final JsonMapper json = JsonMapper.builder().build();

    private static final double LAT = 38.7167;
    private static final double LON = -9.1333;

    @Test
    void liestKnotenUndFlachenMitMittelpunktUndSortiertNachEntfernung() {
        String body = """
                {"elements":[
                  {"type":"node","id":222,"lat":38.7200,"lon":-9.1300,
                   "tags":{"name":"Café Nova","amenity":"cafe","cuisine":"coffee_shop;Cake","opening_hours":"Mo-Su 09:00-24:00","addr:street":"Rua do Ouro","addr:housenumber":"12"}},
                  {"type":"node","id":111,"lat":38.7172,"lon":-9.1340,
                   "tags":{"name":"Tasca do Kiko","amenity":"restaurant","cuisine":"portuguese","opening_hours":"Mo-Fr 12:00-15:00, 18:30-21:30; Sa 12:00-16:00"}},
                  {"type":"way","id":333,"center":{"lat":38.7180,"lon":-9.1310},
                   "tags":{"name":"Pizza Roma","amenity":"restaurant","cuisine":"Italian, pizza"}},
                  {"type":"node","id":444,"lat":38.7160,"lon":-9.1330,"tags":{"amenity":"restaurant"}},
                  {"type":"node","id":555,"lat":38.7160,"lon":-9.1330,"tags":{"name":"Apotheke","amenity":"pharmacy"}},
                  {"type":"way","id":666,"tags":{"name":"Ohne Mittelpunkt","amenity":"restaurant"}}
                ]}
                """;
        List<Place> places = parser.parse(json.readTree(body), LAT, LON);

        assertThat(places).extracting(Place::name).containsExactly("Tasca do Kiko", "Pizza Roma", "Café Nova");
        Place first = places.get(0);
        assertThat(first.osmId()).isEqualTo("node/111");
        assertThat(first.mapUrl()).isEqualTo("https://www.openstreetmap.org/node/111");
        assertThat(first.amenity()).isEqualTo("restaurant");
        assertThat(first.cuisines()).containsExactly("portuguese");
        assertThat(first.distanceM()).isBetween(20, 90);
        assertThat(first.addressLine()).isNull();
        Place way = places.get(1);
        assertThat(way.osmId()).isEqualTo("way/333");
        assertThat(way.cuisines()).containsExactly("italian", "pizza");
        Place cafe = places.get(2);
        assertThat(cafe.cuisines()).containsExactly("coffee_shop", "cake");
        assertThat(cafe.addressLine()).isEqualTo("Rua do Ouro 12");
        assertThat(cafe.distanceM()).isGreaterThan(way.distanceM());
        assertThat(cafe.openingHours()).isEqualTo("Mo-Su 09:00-24:00");
    }

    @Test
    void leereUndKaputteAntwortenGebenEineLeereListe() {
        assertThat(parser.parse(json.readTree("{\"elements\":[]}"), LAT, LON)).isEmpty();
        assertThat(parser.parse(json.readTree("{\"remark\":\"runtime error\"}"), LAT, LON)).isEmpty();
        assertThat(parser.parse(null, LAT, LON)).isEmpty();
    }

    @Test
    void hochstensMaxResultsNaechsteTreffer() {
        StringBuilder body = new StringBuilder("{\"elements\":[");
        for (int i = 0; i < OverpassParser.MAX_RESULTS + 50; i++) {
            // alle in gleicher Entfernung südlich, zunehmender Ost-Versatz → Entfernung steigt mit i
            body.append(i > 0 ? "," : "")
                    .append("{\"type\":\"node\",\"id\":").append(1_000_000 + i).append(",\"lat\":38.7100,\"lon\":")
                    .append(String.format(java.util.Locale.ROOT, "%.6f", -9.1333 + i * 0.0001))
                    .append(",\"tags\":{\"name\":\"B").append(i).append("\",\"amenity\":\"restaurant\"}}");
        }
        body.append("]}");
        List<Place> places = parser.parse(json.readTree(body.toString()), LAT, LON);
        assertThat(places).hasSize(OverpassParser.MAX_RESULTS);
        for (int i = 1; i < places.size(); i++) {
            assertThat(places.get(i).distanceM()).isGreaterThanOrEqualTo(places.get(i - 1).distanceM());
        }
        assertThat(places.get(0).name()).isEqualTo("B0");
    }

    @Test
    void kuechenCodesUndWorte() {
        assertThat(Cuisines.codes("Italian; Pizza")).containsExactly("italian", "pizza");
        assertThat(Cuisines.codes(" burger ,ice_cream")).containsExactly("burger", "ice_cream");
        assertThat(Cuisines.codes(null)).isEmpty();
        assertThat(Cuisines.codes("  ")).isEmpty();
        assertThat(Cuisines.label("steak_house")).isEqualTo("Steakhaus");
        assertThat(Cuisines.label("fusion_cuisine")).isEqualTo("Fusion cuisine");
        assertThat(Cuisines.label(List.of("italian", "pizza"))).isEqualTo("italienisch, Pizza");
        assertThat(Cuisines.label(List.of())).isNull();
    }

    @Test
    void luftlinie() {
        // Nordtor des Lissaboner Bahnhofs ca. 1 km nördlich des Ausgangspunkts
        assertThat(Geo.distanceMeters(38.7167, -9.1333, 38.7257, -9.1333)).isBetween(990, 1010);
        assertThat(Geo.distanceMeters(38.7167, -9.1333, 38.7167, -9.1333)).isZero();
    }

    @Test
    void lesbarerNameBeiFremderSchrift() {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        var tags = json.readTree("{\"name\":\"一蘭 浅草店\",\"name:en\":\"Ichiran Asakusa\",\"name:ja-Latn\":\"Ichiran Asakusa-ten\"}");
        org.assertj.core.api.Assertions.assertThat(OverpassParser.readable(tags, "一蘭 浅草店")).isEqualTo("Ichiran Asakusa");
        var same = json.readTree("{\"name\":\"Café Central\",\"name:de\":\"Café Central\"}");
        org.assertj.core.api.Assertions.assertThat(OverpassParser.readable(same, "Café Central")).isNull();
    }

    @Test
    void verwirftNamenDieNachAufzaehlungAussehen() {
        assertThat(OverpassParser.looksLikeListing("Salida y llegada de, Senderismo, treeking, Gran Canaria, Tejeda, Canarias")).isTrue();
        assertThat(OverpassParser.looksLikeListing("Tasca do Kiko")).isFalse();
        assertThat(OverpassParser.looksLikeListing("Pizza, Pasta, Bar")).isFalse();
    }
}
