package com.dmnkels.vacationplanner.budget.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CostItemTest {

    final UUID trip = UUID.randomUUID();
    final UUID user = UUID.randomUUID();
    final LocalDate anzahlung = LocalDate.of(2027, 2, 1);
    final LocalDate restzahlung = LocalDate.of(2027, 4, 1);

    CostAmount euro(String estimate, String actual) {
        return new CostAmount(estimate == null ? null : new BigDecimal(estimate),
                actual == null ? null : new BigDecimal(actual), null, null).inTripCurrency("EUR");
    }

    Payment planned(UUID itemId, LocalDate date, String amount) {
        return new Payment(UUID.randomUUID(), itemId, date, new BigDecimal(amount), null, null);
    }

    @Test
    void bezahltUndOffenErgebenSichAusDenZahlungen() {
        CostItem item = CostItem.create(null, trip, CostCategory.ACCOMMODATION, "  Hotel  ", ReferenceType.ACCOMMODATION,
                UUID.randomUUID(), euro("1500", null), null, List.of(), 0);
        Payment gezahlt = new Payment(UUID.randomUUID(), item.id(), anzahlung, new BigDecimal("300"), anzahlung, user);
        item = item.withDetails(item.category(), item.title(), item.referenceType(), item.referenceId(), item.amount(),
                null, List.of(gezahlt, planned(item.id(), restzahlung, "1200")));

        assertThat(item.title()).isEqualTo("Hotel");
        assertThat(item.isBooked()).isFalse();
        assertThat(item.effectiveInTripCurrency().toBigDecimal()).isEqualByComparingTo("1500.00");
        assertThat(item.paidInTripCurrency().toBigDecimal()).isEqualByComparingTo("300.00");
        assertThat(item.openInTripCurrency().toBigDecimal()).isEqualByComparingTo("1200.00");
        assertThat(item.nextDueDate()).isEqualTo(restzahlung);
        assertThat(item.nextDueAmountInTripCurrency()).isEqualByComparingTo("1200.00");
    }

    @Test
    void istBetragZaehltSobaldGebucht() {
        CostItem item = CostItem.create(null, trip, CostCategory.TRANSPORT, "Flug", null, null, euro("900", "820"), user,
                List.of(), 0);

        assertThat(item.isBooked()).isTrue();
        assertThat(item.effectiveInTripCurrency().toBigDecimal()).isEqualByComparingTo("820.00");
        assertThat(item.nextDueDate()).isNull();
        assertThat(item.nextDueAmountInTripCurrency()).isNull();
    }

    @Test
    void fremdwaehrungZaehltInReisewaehrung() {
        CostAmount dollar = new CostAmount(new BigDecimal("1000"), null, "USD", new BigDecimal("0.9")).inTripCurrency("EUR");
        CostItem item = CostItem.create(null, trip, CostCategory.OTHER, "Mietwagen", null, null, dollar, null,
                List.of(planned(null, anzahlung, "400"), planned(null, anzahlung, "600")), 0);

        assertThat(item.effectiveInTripCurrency().toBigDecimal()).isEqualByComparingTo("900.00");
        assertThat(item.nextDueAmountInTripCurrency()).isEqualByComparingTo("900.00");
    }

    @Test
    void fremdwaehrungSummiertZahlungenVorDerUmrechnung() {
        // 10,06 USD × 0,9 = 9,054 → einzeln gerundet 9,05 + 9,05 = 18,10; 20,12 USD × 0,9 = 18,108 → 18,11.
        // Einzeln umgerechnet bliebe bei vollständig bezahlter Position 0,01 offen (Review zu PR #52).
        CostAmount dollar = new CostAmount(new BigDecimal("20.12"), null, "USD", new BigDecimal("0.9")).inTripCurrency("EUR");
        CostItem bezahlt = CostItem.create(null, trip, CostCategory.OTHER, "Mietwagen", null, null, dollar, null,
                List.of(new Payment(UUID.randomUUID(), null, anzahlung, new BigDecimal("10.06"), anzahlung, user),
                        new Payment(UUID.randomUUID(), null, anzahlung, new BigDecimal("10.06"), anzahlung, user)), 0);
        CostItem offen = CostItem.create(null, trip, CostCategory.OTHER, "Mietwagen", null, null, dollar, null,
                List.of(planned(null, anzahlung, "10.06"), planned(null, anzahlung, "10.06")), 0);

        assertThat(bezahlt.paidInTripCurrency().toBigDecimal()).isEqualByComparingTo("18.11");
        assertThat(bezahlt.openInTripCurrency().toBigDecimal()).isEqualByComparingTo("0.00");
        assertThat(offen.nextDueAmountInTripCurrency()).isEqualByComparingTo("18.11");
    }

    @Test
    void mehrGezahltAlsKostetBleibtBeiNullOffen() {
        CostItem item = CostItem.create(null, trip, CostCategory.ACTIVITY, "Tour", null, null, euro(null, "100"), user,
                List.of(new Payment(UUID.randomUUID(), null, anzahlung, new BigDecimal("150"), anzahlung, user)), 0);

        assertThat(item.paidInTripCurrency().toBigDecimal()).isEqualByComparingTo("150.00");
        assertThat(item.openInTripCurrency().toBigDecimal()).isEqualByComparingTo("0.00");
    }

    @Test
    void naechsteFaelligkeitZaehltNurDiesenTag() {
        CostItem item = CostItem.create(null, trip, CostCategory.ACCOMMODATION, "Hotel", null, null, euro("1500", null),
                null, List.of(planned(null, restzahlung, "200"), planned(null, anzahlung, "300"),
                        planned(null, anzahlung, "100")), 0);

        assertThat(item.nextDueDate()).isEqualTo(anzahlung);
        assertThat(item.nextDueAmountInTripCurrency()).isEqualByComparingTo("400.00");
    }

    @Test
    void withDetailsBehaeltIdentitaet() {
        CostItem item = CostItem.create(null, trip, CostCategory.OTHER, "Alt", null, null, euro("10", null), null,
                List.of(), 3);
        Instant vorher = item.createdAt();

        CostItem geaendert = item.withDetails(CostCategory.TRANSPORT, "Neu", null, null, euro("20", null), null, List.of());

        assertThat(geaendert.id()).isEqualTo(item.id());
        assertThat(geaendert.tripId()).isEqualTo(trip);
        assertThat(geaendert.position()).isEqualTo(3);
        assertThat(geaendert.createdAt()).isEqualTo(vorher);
        assertThat(geaendert.title()).isEqualTo("Neu");
        assertThat(geaendert.payments()).isEmpty();
    }

    @Test
    void unpassendeAngabenWerdenAbgelehnt() {
        assertThatThrownBy(() -> CostItem.create(null, trip, CostCategory.OTHER, "  ", null, null, euro("10", null), null,
                List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Titel");
        assertThatThrownBy(() -> CostItem.create(null, trip, CostCategory.OTHER, "Bezug", ReferenceType.ROUTE, null,
                euro("10", null), null, List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Id des Eintrags");
        assertThatThrownBy(() -> CostItem.create(null, trip, CostCategory.OTHER, "Nur geschätzt", null, null,
                euro("10", null), user, List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Gebucht von");
    }

    @Test
    void zahlungenFremderPositionenWerdenAbgelehntUndZuVieleGebenEinenKonflikt() {
        // Beim Laden aus der Datenbank schützt der Konstruktor vor Zahlungen fremder Positionen …
        UUID itemId = UUID.randomUUID();
        assertThatThrownBy(() -> new CostItem(itemId, trip, CostCategory.OTHER, "X", null, null, euro("10", null), null,
                List.of(planned(UUID.randomUUID(), anzahlung, "1")), 0, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("anderen Position");
        // … beim Anlegen schreibt die Position ihre Id auf jede Zahlung.
        CostItem angelegt = CostItem.create(itemId, trip, CostCategory.OTHER, "X", null, null, euro("10", null), null,
                List.of(planned(UUID.randomUUID(), anzahlung, "1")), 0);
        assertThat(angelegt.payments()).singleElement().extracting(Payment::costItemId).isEqualTo(itemId);

        List<Payment> viele = IntStream.range(0, CostItem.MAX_PAYMENTS + 1)
                .mapToObj(i -> planned(null, anzahlung, "1")).toList();
        assertThatThrownBy(() -> CostItem.create(null, trip, CostCategory.OTHER, "X", null, null, euro("10", null), null,
                viele, 0))
                .isInstanceOf(IllegalStateException.class);
    }
}
