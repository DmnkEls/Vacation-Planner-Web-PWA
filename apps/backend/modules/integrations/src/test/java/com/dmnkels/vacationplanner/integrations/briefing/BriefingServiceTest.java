package com.dmnkels.vacationplanner.integrations.briefing;

import com.dmnkels.vacationplanner.integrations.restaurants.OverpassClient;
import com.dmnkels.vacationplanner.integrations.wiki.WikiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Constructor;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Reise-Briefing (#118): Land per OSM, feste Daten, Wikivoyage-Abschnitte. */
class BriefingServiceTest {

    static final String JAPAN = "{\"elements\":[{\"type\":\"area\",\"id\":3600382313,\"tags\":{\"ISO3166-1\":\"JP\",\"name\":\"日本\",\"wikidata\":\"Q17\"}}]}";
    static final String TEXT = """
            Japan ist ein Inselstaat.

            == Anreise ==
            Mit dem Flugzeug.

            == Sicherheit ==
            Japan gilt als sehr sicher. Notruf Polizei 110.

            == Regeln und Respekt ==
            Schuhe ausziehen.
            === Trinkgeld ===
            Trinkgeld ist unüblich.

            == Literatur ==
            Bücher.
            """;

    static final class FakeOverpass implements OverpassClient {
        String country = JAPAN;
        boolean fail;
        final AtomicInteger calls = new AtomicInteger();

        @Override public String fetchFood(double lat, double lon, int radiusM) { throw new UnsupportedOperationException(); }
        @Override public String fetchSights(double lat, double lon, int radiusM) { throw new UnsupportedOperationException(); }
        @Override public String fetchCountry(double lat, double lon) {
            calls.incrementAndGet();
            if (fail) {
                throw new IllegalStateException("offline");
            }
            return country;
        }
    }

    FakeOverpass overpass;
    MockRestServiceServer server;
    BriefingService service;

    @BeforeEach
    void setUp() throws Exception {
        overpass = new FakeOverpass();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        Constructor<WikiClient> c = WikiClient.class.getDeclaredConstructor(String.class, String.class, String.class, String.class, RestClient.Builder.class);
        c.setAccessible(true);
        WikiClient wiki = c.newInstance("https://wd.test/api", "https://%s.wp.test/summary/", "https://%s.wv.test/api", "vp/test", builder);
        service = new BriefingService(overpass, wiki, JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void laenderTabelleIstVollstaendigUndPlausibel() {
        Set<String> iso = Set.of(Locale.getISOCountries());
        assertThat(CountryFacts.size()).isGreaterThanOrEqualTo(50);
        for (String code : iso) {
            CountryFacts f = CountryFacts.of(code);
            if (f == null) {
                continue;
            }
            assertThat(f.plugs()).allMatch(p -> p.matches("[A-O]"));
            assertThat(f.voltage()).matches("\\d{3}(/\\d{3})?");
            assertThat(f.police()).matches("\\d{2,5}");
            assertThat(List.of("NONE", "INCLUDED", "ROUND", "USUAL", "EXPECTED")).contains(f.tipping());
        }
        assertThat(CountryFacts.of("JP").tipping()).isEqualTo("NONE");
        assertThat(CountryFacts.of("JP").plugs()).containsExactly("A", "B");
        assertThat(CountryFacts.of("US").tipping()).isEqualTo("EXPECTED");
        assertThat(CountryFacts.of("XX")).isNull();
        assertThat(Arrays.stream(Locale.getISOCountries()).filter(c -> CountryFacts.of(c) != null).count())
                .as("alle Codes sind echte ISO-Länder").isEqualTo(CountryFacts.size());
    }

    @Test
    void waehltNurReiserelevanteAbschnitte() {
        List<Briefing.Section> picked = BriefingService.pick(TEXT);
        assertThat(picked).extracting(Briefing.Section::title).containsExactly("Sicherheit", "Regeln und Respekt", "Trinkgeld");
        assertThat(picked.get(0).text()).isEqualTo("Japan gilt als sehr sicher. Notruf Polizei 110.");
        assertThat(BriefingService.pick("== Regeln und Respekt ==\n=== Begrüßung ===\nHände schütteln.\n=== Kleidung ===\nEher schick.\n== Klima ==\nWarm.\n"))
                .as("Text nur in Unterabschnitten").extracting(Briefing.Section::text).containsExactly("Begrüßung:\nHände schütteln.\nKleidung:\nEher schick.");
        assertThat(BriefingService.shorten("Satz eins. ".repeat(300))).hasSizeLessThanOrEqualTo(BriefingService.MAX_SECTION + 2).endsWith(" …");
    }

    @Test
    void briefingAusLandDatenUndWikivoyage() {
        server.expect(requestTo("https://wd.test/api?action=wbgetentities&ids=Q17&props=sitelinks&format=json"))
                .andRespond(withSuccess("{\"entities\":{\"Q17\":{\"sitelinks\":{\"dewikivoyage\":{\"title\":\"Japan\"}}}}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://de.wv.test/api?action=query&prop=extracts&explaintext=1&exsectionformat=wiki&redirects=1&format=json&titles=Japan"))
                .andRespond(withSuccess("{\"query\":{\"pages\":{\"1\":{\"title\":\"Japan\",\"extract\":" + JsonMapper.builder().build().writeValueAsString(TEXT) + "}}}}",
                        MediaType.APPLICATION_JSON));

        Briefing b = service.briefing(35.0, 135.77).orElseThrow();

        assertThat(b.countryCode()).isEqualTo("JP");
        assertThat(b.countryName()).isEqualTo("Japan");
        assertThat(b.currency()).isEqualTo("JPY");
        assertThat(b.facts().police()).isEqualTo("110");
        assertThat(b.sections()).hasSize(3);
        assertThat(b.wikivoyage().url()).isEqualTo("https://de.wikivoyage.org/wiki/Japan");
        assertThat(b.hint()).isNull();

        service.briefing(35.001, 135.771); // gleicher gerundeter Ort, Abschnitte aus dem Speicher
        assertThat(overpass.calls.get()).isEqualTo(1);
        server.verify();
    }

    @Test
    void ohneWikivoyageTrotzdemDieFestenDaten() {
        server.expect(requestTo("https://wd.test/api?action=wbgetentities&ids=Q17&props=sitelinks&format=json")).andRespond(withServerError());

        Briefing b = service.briefing(35.0, 135.77).orElseThrow();
        assertThat(b.facts()).isNotNull();
        assertThat(b.sections()).isEmpty();
        assertThat(b.hint()).contains("Wikivoyage");
    }

    @Test
    void hoheSeeUndAusfall() {
        overpass.country = "{\"elements\":[]}";
        assertThat(service.briefing(0, -30)).isEmpty();
        overpass.fail = true;
        assertThatThrownBy(() -> service.briefing(10, 10)).isInstanceOf(BriefingUnavailableException.class);
        assertThatThrownBy(() -> service.briefing(91, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
