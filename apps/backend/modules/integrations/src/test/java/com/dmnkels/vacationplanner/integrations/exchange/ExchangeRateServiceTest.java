package com.dmnkels.vacationplanner.integrations.exchange;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Tageskurse (#110): EZB-Datei lesen, über den Euro umrechnen, letzten Stand bei Ausfall weiter nutzen. */
class ExchangeRateServiceTest {

    static final String XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gesmes:Envelope xmlns:gesmes="http://www.gesmes.org/xml/2002-08-01" xmlns="http://www.ecb.int/vocabulary/2002-08-01/eurofxref">
              <gesmes:subject>Reference rates</gesmes:subject>
              <Cube>
                <Cube time="2026-12-04">
                  <Cube currency="USD" rate="1.0500"/>
                  <Cube currency="JPY" rate="160.00"/>
                  <Cube currency="CHF" rate="0.9400"/>
                </Cube>
              </Cube>
            </gesmes:Envelope>
            """;

    /** Uhr, die der Test vorstellen kann. */
    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-12-04T17:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    /** EZB-Ersatz: liefert der Reihe nach die vorbereiteten Antworten, {@code null} = nicht erreichbar. */
    static final class FakeEcb extends EcbClient {
        final Deque<EcbRates> answers = new ArrayDeque<>();
        int calls;

        FakeEcb() {
            super(URI.create("https://ecb.test"), "test", RestClient.builder());
        }

        @Override
        public EcbRates latest() {
            calls++;
            EcbRates next = answers.isEmpty() ? null : answers.poll();
            if (next == null) {
                throw new IllegalStateException("offline");
            }
            return next;
        }
    }

    static EcbRates rates(String date, Map<String, BigDecimal> perEur) {
        return new EcbRates(LocalDate.parse(date), perEur);
    }

    @Test
    void parserLiestDatumUndKurse() {
        EcbRates r = EcbRatesParser.parse(XML);
        assertThat(r.date()).isEqualTo(LocalDate.parse("2026-12-04"));
        assertThat(r.perEur("JPY")).isEqualByComparingTo("160");
        assertThat(r.perEur("EUR")).isEqualByComparingTo("1");
        assertThat(r.perEur("XXX")).isNull();
    }

    @Test
    void parserLehntDtdAb() {
        String evil = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>";
        assertThatThrownBy(() -> EcbRatesParser.parse(evil)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void clientHoltDieDateiMitUserAgent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://ecb.test/daily.xml"))
                .andExpect(header("User-Agent", "vp/test"))
                .andRespond(withSuccess(XML, MediaType.APPLICATION_XML));

        EcbRates r = new EcbClient(URI.create("https://ecb.test/daily.xml"), "vp/test", builder).latest();

        assertThat(r.perEur("USD")).isEqualByComparingTo("1.05");
        server.verify();
    }

    @Test
    void rechnetUeberDenEuro() {
        FakeEcb ecb = new FakeEcb();
        ecb.answers.add(rates("2026-12-04", Map.of("JPY", new BigDecimal("160"), "USD", new BigDecimal("1.05"))));
        ExchangeRateService service = new ExchangeRateService(ecb, new MovableClock());

        assertThat(service.rate("jpy", "EUR").rate()).isEqualByComparingTo("0.00625");
        assertThat(service.rate("EUR", "JPY").rate()).isEqualByComparingTo("160");
        assertThat(service.rate("USD", "JPY").rate()).isEqualByComparingTo("152.3809524");
        ExchangeRateService.Rate same = service.rate("EUR", "EUR");
        assertThat(same.rate()).isEqualByComparingTo("1");
        assertThat(same.date()).isEqualTo(LocalDate.parse("2026-12-04"));
        assertThat(same.source()).isEqualTo("EZB");
        assertThat(ecb.calls).isEqualTo(1);
    }

    @Test
    void unbekannteOderUngueltigeWaehrungIstEinEingabefehler() {
        FakeEcb ecb = new FakeEcb();
        ecb.answers.add(rates("2026-12-04", Map.of("JPY", new BigDecimal("160"))));
        ExchangeRateService service = new ExchangeRateService(ecb, new MovableClock());

        assertThatThrownBy(() -> service.rate("XYZ", "EUR")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("XYZ");
        assertThatThrownBy(() -> service.rate("Euro", "EUR")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nachSechsStundenNeuFragenUndBeiAusfallDenLetztenStandNutzen() {
        FakeEcb ecb = new FakeEcb();
        MovableClock clock = new MovableClock();
        ecb.answers.add(rates("2026-12-04", Map.of("JPY", new BigDecimal("160"))));
        ExchangeRateService service = new ExchangeRateService(ecb, clock);
        service.rate("JPY", "EUR");

        clock.now = clock.now.plus(Duration.ofHours(5));
        service.rate("JPY", "EUR");
        assertThat(ecb.calls).isEqualTo(1);

        clock.now = clock.now.plus(Duration.ofHours(2));
        ExchangeRateService.Rate r = service.rate("JPY", "EUR"); // EZB aus → alter Stand
        assertThat(r.date()).isEqualTo(LocalDate.parse("2026-12-04"));
        assertThat(ecb.calls).isEqualTo(2);

        service.rate("JPY", "EUR"); // nicht sofort wieder fragen
        assertThat(ecb.calls).isEqualTo(2);

        clock.now = clock.now.plus(Duration.ofMinutes(61));
        ecb.answers.add(rates("2026-12-05", Map.of("JPY", new BigDecimal("170"))));
        assertThat(service.rate("JPY", "EUR").date()).isEqualTo(LocalDate.parse("2026-12-05"));
    }

    @Test
    void ohneJedenStandIstDerDienstNichtVerfuegbar() {
        ExchangeRateService service = new ExchangeRateService(new FakeEcb(), new MovableClock());
        assertThatThrownBy(() -> service.rate("JPY", "EUR")).isInstanceOf(ExchangeRatesUnavailableException.class);
    }
}
