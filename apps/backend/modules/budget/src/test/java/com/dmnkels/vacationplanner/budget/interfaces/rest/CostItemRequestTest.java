package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;
import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SplitMode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CostItemRequestTest {

    final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    List<PaymentRequest> anUndRest() {
        return List.of(new PaymentRequest(null, LocalDate.of(2027, 2, 1), new BigDecimal("300"), null, null),
                new PaymentRequest(null, LocalDate.of(2027, 4, 1), new BigDecimal("1200"), null, null));
    }

    Set<String> fehler(CostItemRequest request) {
        Set<String> messages = new java.util.HashSet<>();
        for (ConstraintViolation<CostItemRequest> violation : validator.validate(request)) {
            messages.add(violation.getMessage());
        }
        return messages;
    }

    @Test
    void gueltigePositionHatKeineFehler() {
        CostItemRequest request = new CostItemRequest(CostCategory.ACCOMMODATION, "Hotel", ReferenceType.ACCOMMODATION,
                java.util.UUID.randomUUID(), new BigDecimal("1500"), null, null, null, null, anUndRest());

        assertThat(fehler(request)).isEmpty();
    }

    @Test
    void ungueltigeAngabenWerdenGemeldet() {
        assertThat(fehler(new CostItemRequest(null, " ", null, null, new BigDecimal("-5"), null, "EU", BigDecimal.ZERO,
                null, anUndRest()))).containsExactlyInAnyOrder("Die Kategorie fehlt.", "Der Titel fehlt.",
                "Der geschätzte Betrag muss größer als 0 sein.", "Währung als ISO-4217-Code, z. B. EUR.",
                "Der Kurs muss größer als 0 sein.");
    }

    @Test
    void betraegeHabenHoechstensZweiNachkommastellenUndNeunVorkommastellen() {
        String meldung = "Höchstens 9 Stellen vor und 2 nach dem Komma.";
        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("0.001"), null, null,
                null, null, null))).containsExactly(meldung);
        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("1000000000"), null,
                null, null, null, null))).containsExactly(meldung);
        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("999999999.99"), null,
                null, null, null, null))).isEmpty();
    }

    @Test
    void fehlerEinerZahlungWerdenDurchgereicht() {
        List<PaymentRequest> zahlungen = List.of(new PaymentRequest(null, null, BigDecimal.ZERO, null, null));

        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null, null,
                null, null, zahlungen))).containsExactlyInAnyOrder("Eine Zahlung braucht ein Datum.",
                "Der Betrag einer Zahlung muss größer als 0 sein.");
    }

    @Test
    void zuVieleZahlungenWerdenGemeldet() {
        List<PaymentRequest> viele = new ArrayList<>();
        for (int i = 0; i <= 20; i++) {
            viele.add(new PaymentRequest(null, LocalDate.of(2027, 2, 1), new BigDecimal("1"), null, null));
        }

        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null, null,
                null, null, viele))).containsExactly("Höchstens 20 Zahlungen je Position.");
    }

    @Test
    void toCommandLaesstFehlendeZahlungenLeer() {
        CostItemRequest request = new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null,
                null, null, null, null);

        assertThat(request.toCommand().payments()).isNull();
    }


    @Test
    void anteileWerdenZurVerteilung() {
        java.util.UUID anna = java.util.UUID.randomUUID();
        java.util.UUID ben = java.util.UUID.randomUUID();
        List<CostItemRequest.ShareRequest> anteile = List.of(new CostItemRequest.ShareRequest(anna, 2),
                new CostItemRequest.ShareRequest(ben, 1));

        CostItemRequest request = new CostItemRequest(CostCategory.ACCOMMODATION, "Zimmer", null, null,
                new BigDecimal("100"), null, null, null, null, null, SplitMode.SHARES, anteile);
        assertThat(fehler(request)).isEmpty();
        assertThat(request.toCommand().distribution().weightsFor(List.of(anna, ben)).values()).containsExactly(2, 1);

        // gleichmäßig: mitgeschickte Anteile zählen nicht
        assertThat(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null, null, null, null,
                null, null, anteile).toCommand().distribution()).isEqualTo(CostDistribution.EQUAL);

        // Gewicht 0 und fehlender Teilnehmer werden gemeldet, nicht still korrigiert
        assertThat(fehler(new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null, null, null,
                null, null, SplitMode.SHARES, List.of(new CostItemRequest.ShareRequest(anna, 0),
                        new CostItemRequest.ShareRequest(null, 1)))))
                .contains("Anteile sind ganze Zahlen von 1 bis 1000.", "Der Anteil braucht einen Teilnehmer.");

        // derselbe Teilnehmer zweimal: unklar, welcher Anteil zählt
        assertThatThrownBy(() -> new CostItemRequest(CostCategory.OTHER, "X", null, null, new BigDecimal("10"), null, null,
                null, null, null, SplitMode.SHARES, List.of(new CostItemRequest.ShareRequest(anna, 1),
                        new CostItemRequest.ShareRequest(anna, 2))).toCommand())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nur ein Anteil");
    }
}
