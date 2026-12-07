package com.dmnkels.vacationplanner.integrations.wiki;

import com.dmnkels.vacationplanner.integrations.restaurants.Place;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Bekanntheit (#109): Zahl der Wikipedia-Sprachen je Ort, ohne dass die Liste an Wikidata scheitern kann. */
class WikidataSightPopularityTest {

    static Place place(String id, String wikidata) {
        return new Place(id, id, "", List.of(), null, 38.7, -9.1, 100, null, null, null, "museum", wikidata, null, null, null, List.of(), null, null);
    }

    @Test
    void zaehltSprachenUndLaesstOrteOhneEintragInRuhe() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://wd.test/api?action=wbgetentities&ids=Q1%7CQ2&props=sitelinks&format=json"))
                .andRespond(withSuccess("{\"entities\":{\"Q1\":{\"sitelinks\":{\"dewiki\":{},\"enwiki\":{},\"frwiki\":{},\"commonswiki\":{}}},"
                        + "\"Q2\":{\"sitelinks\":{\"enwiki\":{},\"enwikivoyage\":{}}}}}", MediaType.APPLICATION_JSON));
        WikidataSightPopularity popularity = new WikidataSightPopularity(
                new WikiClient("https://wd.test/api", "https://%s.wp.test/", "vp/test", builder), JsonMapper.builder().build());

        List<Place> result = popularity.enrich(List.of(place("node/1", "Q1"), place("node/2", "Q2"), place("node/3", null)));

        assertThat(result).extracting(Place::languages).containsExactly(3, 1, null);
        server.verify();
    }

    @Test
    void beiAusfallBleibtAllesWieEsWar() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://wd.test/api?action=wbgetentities&ids=Q1&props=sitelinks&format=json")).andRespond(withServerError());
        WikidataSightPopularity popularity = new WikidataSightPopularity(
                new WikiClient("https://wd.test/api", "https://%s.wp.test/", "vp/test", builder), JsonMapper.builder().build());

        List<Place> places = List.of(place("node/1", "Q1"));
        assertThat(popularity.enrich(places)).isSameAs(places);
    }
}
