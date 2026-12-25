package com.dmnkels.vacationplanner.integrations.wiki;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Wikipedia-Auszug (#117): Wikidata → deutscher, sonst englischer Artikel; Bekanntheit = Zahl der Sprachen. */
class WikiServiceTest {

    static final String ENTITY = "https://wd.test/api?action=wbgetentities&ids=Q123&props=sitelinks&format=json";

    MockRestServiceServer server;
    WikiService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        WikiClient client = new WikiClient("https://wd.test/api", "https://%s.wp.test/summary/", "vp/test", builder);
        service = new WikiService(client, JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC));
    }

    static String entity(String sitelinks) {
        return "{\"entities\":{\"Q123\":{\"id\":\"Q123\",\"sitelinks\":{" + sitelinks + "}}}}";
    }

    @Test
    void nimmtDenDeutschenArtikelUndZaehltNurSprachWikipedias() {
        server.expect(requestTo(ENTITY)).andExpect(header("User-Agent", "vp/test"))
                .andRespond(withSuccess(entity("\"dewiki\":{\"title\":\"Fushimi Inari-taisha\"},\"enwiki\":{\"title\":\"Fushimi Inari-taisha\"},"
                        + "\"jawiki\":{\"title\":\"伏見稲荷大社\"},\"commonswiki\":{\"title\":\"x\"},\"dewikivoyage\":{\"title\":\"y\"}"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://de.wp.test/summary/Fushimi_Inari-taisha"))
                .andRespond(withSuccess("{\"title\":\"Fushimi Inari-taisha\",\"extract\":\"Der Fushimi Inari-taisha ist ein Shintō-Schrein in Kyōto.\","
                        + "\"content_urls\":{\"desktop\":{\"page\":\"https://de.wikipedia.org/wiki/Fushimi_Inari-taisha\"}}}", MediaType.APPLICATION_JSON));

        WikiSummary s = service.summary("Q123").orElseThrow();

        assertThat(s.language()).isEqualTo("de");
        assertThat(s.extract()).startsWith("Der Fushimi Inari-taisha");
        assertThat(s.url()).isEqualTo("https://de.wikipedia.org/wiki/Fushimi_Inari-taisha");
        assertThat(s.languages()).as("de, en, ja – nicht commons, nicht wikivoyage").isEqualTo(3);
        assertThat(s.license()).isEqualTo("CC BY-SA 4.0");
        server.verify();
    }

    @Test
    void ohneDeutschenArtikelDerEnglischeUndBeiFehlendemArtikelLeer() {
        server.expect(requestTo(ENTITY))
                .andRespond(withSuccess(entity("\"dewiki\":{\"title\":\"Gelöscht\"},\"enwiki\":{\"title\":\"Sé Cathedral\"}"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://de.wp.test/summary/Gel%C3%B6scht")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("https://en.wp.test/summary/S%C3%A9_Cathedral"))
                .andRespond(withSuccess("{\"title\":\"Sé Cathedral\",\"extract\":\"The Lisbon Cathedral is the oldest church in the city.\"}", MediaType.APPLICATION_JSON));

        WikiSummary s = service.summary("Q123").orElseThrow();
        assertThat(s.language()).isEqualTo("en");
        assertThat(s.url()).as("Ersatz-Link, wenn die Antwort keinen nennt").isEqualTo("https://en.wikipedia.org/wiki/Sé_Cathedral");
    }

    @Test
    void ohneArtikelLeerUndDasErgebnisBleibtImSpeicher() {
        server.expect(ExpectedCount.once(), requestTo(ENTITY)).andRespond(withSuccess(entity("\"frwiki\":{\"title\":\"x\"}"), MediaType.APPLICATION_JSON));

        assertThat(service.summary("Q123")).isEqualTo(Optional.empty());
        assertThat(service.summary("Q123")).isEqualTo(Optional.empty());
        server.verify();
    }

    /** Überlastung kommt mit HTTP 200 und ist trotzdem kein „nicht gefunden“. */
    @Test
    void ueberlasteteAntwortWirdWiederholt() {
        String busy = "{\"error\":{\"code\":\"cirrussearch-too-busy-error\",\"info\":\"Search is currently too busy.\"},\"servedby\":\"mw\"}";
        server.expect(ExpectedCount.once(), requestTo(ENTITY)).andRespond(withSuccess(busy, MediaType.APPLICATION_JSON));
        server.expect(ExpectedCount.once(), requestTo(ENTITY)).andRespond(withSuccess(entity("\"dewiki\":{\"title\":\"Dom\"}"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://de.wp.test/summary/Dom")).andRespond(withSuccess("{\"title\":\"Dom\",\"extract\":\"Der Dom ist eine Kirche.\"}", MediaType.APPLICATION_JSON));
        assertThat(service.summary("Q123")).hasValueSatisfying(s -> assertThat(s.extract()).startsWith("Der Dom"));

        server.reset();
        server.expect(ExpectedCount.times(3), requestTo(ENTITY.replace("Q123", "Q9"))).andRespond(withSuccess(busy, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> service.summary("Q9")).isInstanceOf(WikiUnavailableException.class);
        server.verify();
    }

    @Test
    void ungueltigeKennungUndAusfall() {
        assertThatThrownBy(() -> service.summary("javascript:1")).isInstanceOf(IllegalArgumentException.class);
        server.expect(requestTo(ENTITY)).andRespond(withServerError());
        assertThatThrownBy(() -> service.summary("Q123")).isInstanceOf(WikiUnavailableException.class);
    }

    @Test
    void nachZuVielenAnfragenIstPauseStattWeiterZuFragen() {
        org.springframework.http.HttpHeaders wait = new org.springframework.http.HttpHeaders();
        wait.set("Retry-After", "40");
        server.expect(ExpectedCount.once(), requestTo(ENTITY)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(wait));

        assertThatThrownBy(() -> service.summary("Q123")).isInstanceOf(WikiUnavailableException.class);
        assertThatThrownBy(() -> service.summary("Q123")).as("fragt in der Pause nicht noch einmal").isInstanceOf(WikiUnavailableException.class);

        server.verify();
        assertThat(WikiClient.pause(wait)).hasSeconds(40);
        assertThat(WikiClient.pause(null)).isEqualTo(WikiClient.MIN_PAUSE);
    }

    @Test
    void kuerztAmSatzende() {
        String sentence = "Ein Satz mit genau etwas Text darin. ";
        String text = sentence.repeat(30);
        String short1 = WikiService.shorten(text);
        assertThat(short1.length()).isLessThanOrEqualTo(WikiService.MAX_EXTRACT);
        assertThat(short1).endsWith(".");
        assertThat(WikiService.shorten("  kurz   und\n gut ")).isEqualTo("kurz und gut");
    }
}
