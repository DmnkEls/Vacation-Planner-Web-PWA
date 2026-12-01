package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostAmount;
import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SplitMode;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.CostItemRepository;
import com.dmnkels.vacationplanner.budget.domain.Payment;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

    @Mock
    CostItemRepository items;

    @Mock
    TripFacts tripFacts;

    @Mock
    TripAccess access;

    @InjectMocks
    BudgetService service;

    final UUID trip = UUID.randomUUID();
    final UUID user = UUID.randomUUID();
    final LocalDate anzahlung = LocalDate.of(2027, 2, 1);

    @BeforeEach
    void reisewaehrung() {
        lenient().when(tripFacts.factOfOrDefault(trip)).thenReturn(new TripFact("EUR", null, null));
    }

    CostItemCommand befehl(String estimate, String currency, BigDecimal kurs, UUID gebuchtVon,
                           List<CostItemCommand.PaymentCommand> zahlungen) {
        return new CostItemCommand(CostCategory.ACCOMMODATION, "Hotel", null, null, new BigDecimal(estimate), null,
                currency, kurs, gebuchtVon, zahlungen);
    }

    CostItemCommand.PaymentCommand zahlung(UUID id, String betrag) {
        return new CostItemCommand.PaymentCommand(id, anzahlung, new BigDecimal(betrag), null, null);
    }

    CostItem vorhandene(UUID itemId, UUID itemTrip, Payment... zahlungen) {
        CostAmount amount = new CostAmount(new BigDecimal("1500"), null, null, null).inTripCurrency("EUR");
        return CostItem.create(itemId, itemTrip, CostCategory.ACCOMMODATION, "Hotel", null, null, amount, null,
                List.of(zahlungen), 0);
    }

    /** Eine gespeicherte Position mit der übergebenen Reihenfolge. */
    CostItem positioniert(int position) {
        return CostItem.create(UUID.randomUUID(), trip, CostCategory.OTHER, "Position " + position, null, null,
                new CostAmount(new BigDecimal("10"), null, null, null).inTripCurrency("EUR"), null, List.of(), position);
    }

    @Test
    void addLegtPositionMitNaechsterNummerAn() {
        when(items.findByTripId(trip)).thenReturn(List.of(positioniert(0), positioniert(1)));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        CostItem item = service.add(trip, befehl("1200", null, null, null, List.of(zahlung(null, "300"))));

        assertThat(item.tripId()).isEqualTo(trip);
        assertThat(item.position()).isEqualTo(2);
        assertThat(item.amount().currency()).isEqualTo("EUR");
        assertThat(item.amount().exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(item.payments()).hasSize(1);
        assertThat(item.payments().get(0).id()).isNotNull();
        assertThat(item.payments().get(0).costItemId()).isEqualTo(item.id());
    }

    @Test
    void addVergibtNachDemLoeschenKeineDoppeltePosition() {
        // 0, 1, 2 → mittlere gelöscht: die Anzahl ist 2, die höchste Position aber 2 – die nächste ist 3
        when(items.findByTripId(trip)).thenReturn(List.of(positioniert(0), positioniert(2)));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.add(trip, befehl("1200", null, null, null, List.of())).position()).isEqualTo(3);
        when(items.findByTripId(trip)).thenReturn(List.of());
        assertThat(service.add(trip, befehl("1200", null, null, null, List.of())).position()).isZero();
    }

    @Test
    void addUebernimmtFremdwaehrungMitKurs() {
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        CostItem item = service.add(trip, befehl("1000", "usd", new BigDecimal("0.9"), null, List.of()));

        assertThat(item.amount().currency()).isEqualTo("USD");
        assertThat(item.effectiveInTripCurrency().toBigDecimal()).isEqualByComparingTo("900.00");
    }

    @Test
    void addBegrenztPositionenJeReise() {
        when(items.countByTripId(trip)).thenReturn((long) BudgetService.MAX_COST_ITEMS_PER_TRIP);

        assertThatThrownBy(() -> service.add(trip, befehl("1200", null, null, null, List.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Höchstens");
        verify(items, never()).save(any());
    }

    @Test
    void gebuchtVonMussTeilnehmerEinerGebuchtenPositionSein() {
        CostItemCommand gebucht = new CostItemCommand(CostCategory.ACCOMMODATION, "Hotel", null, null,
                new BigDecimal("1200"), new BigDecimal("1000"), null, null, user, List.of());

        // Nicht an der Reise beteiligt
        when(access.roleOf(trip, user)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.add(trip, gebucht))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Teilnehmer");

        // Ohne Ist-Betrag passt „gebucht von“ nicht zur Position – auch für Teilnehmer
        when(access.roleOf(trip, user)).thenReturn(Optional.of(TripRole.EDITOR));
        assertThatThrownBy(() -> service.add(trip, befehl("1200", null, null, user, List.of())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gebuchten Position");

        // Teilnehmer der Reise mit Ist-Betrag: wird übernommen
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.add(trip, gebucht).bookedBy()).isEqualTo(user);
    }

    @Test
    void updateErsetztZahlungenUndBehaeltBekannteIds() {
        UUID itemId = UUID.randomUUID();
        UUID bekannteZahlung = UUID.randomUUID();
        CostItem vorhandene = vorhandene(itemId, trip, new Payment(bekannteZahlung, itemId, anzahlung,
                new BigDecimal("100"), null, null));
        when(items.findById(itemId)).thenReturn(Optional.of(vorhandene));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        CostItem geaendert = service.update(trip, itemId,
                befehl("1500", null, null, null, List.of(zahlung(bekannteZahlung, "300"), zahlung(null, "1200"))));

        assertThat(geaendert.id()).isEqualTo(itemId);
        assertThat(geaendert.payments()).hasSize(2);
        assertThat(geaendert.payments().get(0).id()).isEqualTo(bekannteZahlung);
        assertThat(geaendert.payments().get(0).amount()).isEqualByComparingTo("300.00");
        assertThat(geaendert.payments().get(1).id()).isNotNull().isNotEqualTo(bekannteZahlung);
    }

    @Test
    void updateOhneZahlungenEntferntAlle() {
        UUID itemId = UUID.randomUUID();
        when(items.findById(itemId)).thenReturn(Optional.of(vorhandene(itemId, trip,
                new Payment(UUID.randomUUID(), itemId, anzahlung, new BigDecimal("100"), null, null))));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.update(trip, itemId, befehl("1500", null, null, null, List.of())).payments()).isEmpty();
    }

    @Test
    void unbekannteOderDoppelteZahlungsIdsWerdenAbgelehnt() {
        UUID itemId = UUID.randomUUID();
        UUID bekannte = UUID.randomUUID();
        when(items.findById(itemId)).thenReturn(Optional.of(vorhandene(itemId, trip,
                new Payment(bekannte, itemId, anzahlung, new BigDecimal("100"), null, null))));

        assertThatThrownBy(() -> service.update(trip, itemId,
                befehl("1500", null, null, null, List.of(zahlung(UUID.randomUUID(), "1")))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gehört nicht zu dieser Position");
        assertThatThrownBy(() -> service.update(trip, itemId,
                befehl("1500", null, null, null, List.of(zahlung(bekannte, "1"), zahlung(bekannte, "2")))))
                .isInstanceOf(IllegalArgumentException.class);
        verify(items, never()).save(any());
    }

    @Test
    void positionAndererReiseGiltAlsNichtGefunden() {
        UUID itemId = UUID.randomUUID();
        when(items.findById(itemId)).thenReturn(Optional.of(vorhandene(itemId, UUID.randomUUID())));

        assertThatThrownBy(() -> service.update(trip, itemId, befehl("1500", null, null, null, List.of())))
                .isInstanceOf(CostItemNotFoundException.class);
        assertThatThrownBy(() -> service.remove(trip, itemId)).isInstanceOf(CostItemNotFoundException.class);
        verify(items, never()).save(any());
        verify(items, never()).deleteById(any());
    }

    @Test
    void removeLoeschtEigenePosition() {
        UUID itemId = UUID.randomUUID();
        when(items.findById(itemId)).thenReturn(Optional.of(vorhandene(itemId, trip)));

        service.remove(trip, itemId);

        verify(items).deleteById(itemId);
    }

    @Test
    void deadlinesMeldenAlleZahlungenFruehesteZuerst() {
        UUID anzahlung = UUID.randomUUID();
        UUID restzahlung = UUID.randomUUID();
        UUID mietwagenZahlung = UUID.randomUUID();
        CostItem hotel = CostItem.create(null, trip, CostCategory.ACCOMMODATION, "Hotel", null, null,
                new CostAmount(new BigDecimal("1500"), null, null, null).inTripCurrency("EUR"), null,
                List.of(new Payment(restzahlung, null, LocalDate.of(2027, 4, 1), new BigDecimal("1200"), null, null),
                        new Payment(anzahlung, null, LocalDate.of(2027, 2, 1), new BigDecimal("300"),
                                LocalDate.of(2027, 1, 28), user)), 0);
        CostItem mietwagen = CostItem.create(null, trip, CostCategory.OTHER, "Mietwagen", ReferenceType.ROUTE,
                UUID.randomUUID(), new CostAmount(new BigDecimal("600"), null, "USD", new BigDecimal("0.5")).inTripCurrency("EUR"),
                null, List.of(new Payment(mietwagenZahlung, null, LocalDate.of(2027, 3, 1), new BigDecimal("600"), null, null)), 1);
        when(items.findByTripId(trip)).thenReturn(List.of(hotel, mietwagen));

        List<TripDeadlines.TripDeadline> deadlines = service.deadlines(trip);

        // auch die bezahlte Anzahlung – mit Bezahltag, damit die Liste „erledigt“ zeigen kann
        assertThat(deadlines).extracting(TripDeadlines.TripDeadline::dueOn, TripDeadlines.TripDeadline::doneOn)
                .containsExactly(tuple(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 28)),
                        tuple(LocalDate.of(2027, 3, 1), null), tuple(LocalDate.of(2027, 4, 1), null));
        assertThat(deadlines.get(0).referenceId()).isEqualTo(anzahlung);
        assertThat(deadlines.get(1).referenceId()).isEqualTo(mietwagenZahlung);
        assertThat(deadlines.get(1).amountInTripCurrency()).isEqualByComparingTo("300.00");
        assertThat(deadlines.get(2).referenceId()).isEqualTo(restzahlung);
        assertThat(deadlines.get(2).amountInTripCurrency()).isEqualByComparingTo("1200.00");
        assertThat(deadlines).allMatch(d -> BudgetDeadlines.KIND.equals(d.kind()));
        assertThat(deadlines.get(2).title()).isEqualTo("Hotel");
    }

    @Test
    void deadlinesUnterscheidenAnUndRestzahlungDerselbenPosition() {
        UUID anzahlungId = UUID.randomUUID();
        UUID restzahlungId = UUID.randomUUID();
        CostItem hotel = CostItem.create(null, trip, CostCategory.ACCOMMODATION, "Hotel", null, null,
                new CostAmount(new BigDecimal("1500"), null, null, null).inTripCurrency("EUR"), null,
                List.of(new Payment(anzahlungId, null, LocalDate.of(2027, 2, 1), new BigDecimal("300"), null, null),
                        new Payment(restzahlungId, null, LocalDate.of(2027, 4, 1), new BigDecimal("1200"), null, null)), 0);
        when(items.findByTripId(trip)).thenReturn(List.of(hotel));

        List<TripDeadlines.TripDeadline> deadlines = service.deadlines(trip);

        assertThat(deadlines).extracting(TripDeadlines.TripDeadline::referenceId)
                .containsExactly(anzahlungId, restzahlungId);
        assertThat(deadlines).extracting(TripDeadlines.TripDeadline::dueOn)
                .containsExactly(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 4, 1));
    }

    @Test
    void lesenUndAufraeumenReichenAnDasRepository() {
        CostItem item = vorhandene(UUID.randomUUID(), trip);
        when(items.findByTripId(trip)).thenReturn(List.of(item));

        assertThat(service.list(trip)).containsExactly(item);
        assertThat(service.summary(trip)).isEqualTo(BudgetSummary.of(List.of(item)));

        service.deleteByTrip(trip);
        verify(items).deleteByTripId(trip);
    }


    @Test
    void anteileGehoerenNurAnTeilnehmerUndSitzenAnDerPosition() {
        UUID anna = UUID.randomUUID();
        UUID ben = UUID.randomUUID();
        CostDistribution anteile = CostDistribution.shares(java.util.Map.of(anna, 2, ben, 1));
        when(access.roleOf(trip, anna)).thenReturn(Optional.of(TripRole.EDITOR));
        when(access.roleOf(trip, ben)).thenReturn(Optional.empty());

        // Ben ist nicht an der Reise: für ihn lässt sich kein Anteil setzen
        assertThatThrownBy(() -> service.add(trip, new CostItemCommand(CostCategory.ACCOMMODATION, "Doppelzimmer", null, null,
                new BigDecimal("300"), null, null, null, null, List.of(), anteile)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Teilnehmer der Reise");
        verify(items, never()).save(any());

        // beide sind Teilnehmer: die Verteilung kommt an die Position
        when(access.roleOf(trip, ben)).thenReturn(Optional.of(TripRole.OWNER));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CostItem item = service.add(trip, new CostItemCommand(CostCategory.ACCOMMODATION, "Doppelzimmer", null, null,
                new BigDecimal("300"), null, null, null, null, List.of(), anteile));
        assertThat(item.distribution().mode()).isEqualTo(SplitMode.SHARES);
        assertThat(item.distribution().weightsFor(List.of(anna, ben)).values()).containsExactly(2, 1);
        // ohne Angabe bleibt es gleichmäßig – der Standard vor #27
        assertThat(service.add(trip, befehl("300", null, null, null, List.of())).distribution()).isEqualTo(CostDistribution.EQUAL);
    }

    @Test
    void updateErsetztDieVerteilungMitDerPosition() {
        UUID itemId = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        UUID ben = UUID.randomUUID();
        CostAmount betrag = new CostAmount(new BigDecimal("300"), null, null, null).inTripCurrency("EUR");
        when(items.findById(itemId)).thenReturn(Optional.of(CostItem.create(itemId, trip, CostCategory.ACCOMMODATION,
                "Doppelzimmer", null, null, betrag, null, List.of(), 0, CostDistribution.shares(java.util.Map.of(anna, 3)))));
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // die Position wird als Ganzes ersetzt: fehlen die Anteile, ist sie wieder gleichmäßig
        assertThat(service.update(trip, itemId, befehl("300", null, null, null, List.of())).distribution())
                .isEqualTo(CostDistribution.EQUAL);

        when(access.roleOf(trip, anna)).thenReturn(Optional.of(TripRole.EDITOR));
        when(access.roleOf(trip, ben)).thenReturn(Optional.of(TripRole.OWNER));
        CostItem geaendert = service.update(trip, itemId, new CostItemCommand(CostCategory.ACCOMMODATION, "Doppelzimmer",
                null, null, new BigDecimal("300"), null, null, null, null, List.of(),
                CostDistribution.shares(java.util.Map.of(anna, 1, ben, 2))));
        assertThat(geaendert.distribution().weightsFor(List.of(anna, ben)).values()).containsExactly(1, 2);
    }
}
