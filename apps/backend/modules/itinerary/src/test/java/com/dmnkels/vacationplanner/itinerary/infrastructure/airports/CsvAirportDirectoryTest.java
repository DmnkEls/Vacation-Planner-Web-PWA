package com.dmnkels.vacationplanner.itinerary.infrastructure.airports;

import com.dmnkels.vacationplanner.itinerary.domain.Airport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Prüft gegen die eingebaute Datei {@code airports/airports-iata.csv} (OurAirports-Auszug, ADR-0015). */
class CsvAirportDirectoryTest {

    private final CsvAirportDirectory directory = new CsvAirportDirectory();

    @Test
    void knownCodesResolveToNameCityAndCoordinates() {
        Airport hamburg = directory.findByCode("HAM").orElseThrow();

        assertThat(hamburg.name()).isEqualTo("Hamburg Helmut Schmidt Airport");
        assertThat(hamburg.city()).isEqualTo("Hamburg");
        assertThat(hamburg.country()).isEqualTo("DE");
        assertThat(hamburg.latitude()).isEqualByComparingTo("53.630402");
        assertThat(hamburg.longitude()).isEqualByComparingTo("9.98823");

        assertThat(directory.findByCode("LIS")).get().extracting(Airport::name, Airport::city)
                .containsExactly("Lisbon Humberto Delgado Airport", "Lisbon");
        assertThat(directory.findByCode("FRA")).get().extracting(Airport::city).isEqualTo("Frankfurt am Main");
        assertThat(directory.findByCode("VIE")).get().extracting(Airport::country).isEqualTo("AT");
    }

    @Test
    void lookupIgnoresCaseAndSurroundingSpaces() {
        assertThat(directory.findByCode(" ham ")).get().extracting(Airport::iata).isEqualTo("HAM");
        assertThat(directory.findByCode("lis")).isPresent();
        assertThat(directory.findByCode(null)).isEmpty();
    }

    @Test
    void unknownCodesStayEmptySoTheyCanBeCapturedFreely() {
        assertThat(directory.findByCode("ZZZ")).isEmpty();
        assertThat(directory.findByCode("")).isEmpty();
        assertThat(directory.findByCode("HAMBURG")).isEmpty();
    }

    @Test
    void theBundledFileHoldsEveryAirportWithAnIataCode() {
        // OurAirports, Stand 2026-11: alle 8.800 Flughäfen mit IATA-Code (groß, mittel, klein) – ohne die
        // 254 Hubschrauber- und Wasserflugplätze, die ebenfalls IATA-Codes tragen, aber kein Ziel einer Reise sind.
        assertThat(directory.size()).isEqualTo(8800);
        assertThat(directory.findByCode("AAA")).get().extracting(Airport::name).isEqualTo("Anaa Airport");
        assertThat(directory.findByCode("ZZV")).get().extracting(Airport::name).isEqualTo("Zanesville Municipal Airport");
        assertThat(directory.findByCode("GWT")).get().extracting(Airport::city).isEqualTo("Sylt");
        assertThat(directory.findByCode("JRB")).isEmpty();
        assertThat(directory.findByCode("TSS")).isEmpty();
    }

    @Test
    void quotedFieldsWithCommasSurvive() {
        assertThat(directory.findByCode("ANX")).get().extracting(Airport::name).isEqualTo("Andøya Airport, Andenes");

        List<String> fields = CsvAirportDirectory.CsvLine.parse(
                "ANX,\"Andøya \"\"Airport, Andenes\"\"\",\"Andenes, Nordland\",NO,69.295193,16.139379");

        assertThat(fields).containsExactly("ANX", "Andøya \"Airport, Andenes\"", "Andenes, Nordland", "NO",
                "69.295193", "16.139379");
    }

    @Test
    void placesCarryTheCodeInUpperCase() {
        assertThat(directory.findByCode("osl")).get().extracting(a -> a.toPlace().code()).isEqualTo("OSL");
        assertThat(directory.findByCode("OSL")).get().extracting(a -> a.toPlace().resolved()).isEqualTo(true);
        assertThat(directory.findByCode("OSL")).get().extracting(a -> a.toPlace().latitude())
                .isEqualTo(new BigDecimal("60.193901"));
    }
}
