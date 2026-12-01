package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import com.dmnkels.vacationplanner.budget.domain.CostAmount;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;
import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SplitMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CostItemRepositoryImplTest {

    @Mock
    CostItemJpaRepository jpa;

    @Mock
    PaymentJpaRepository payments;

    @Mock
    CostItemShareJpaRepository shares;

    @InjectMocks
    CostItemRepositoryImpl repository;

    final UUID trip = UUID.randomUUID();

    CostItem position(UUID id, String... betraege) {
        List<com.dmnkels.vacationplanner.budget.domain.Payment> zahlungen = java.util.Arrays.stream(betraege)
                .map(betrag -> new com.dmnkels.vacationplanner.budget.domain.Payment(UUID.randomUUID(), id,
                        LocalDate.of(2027, 2, 1), new BigDecimal(betrag), null, null)).toList();
        return CostItem.create(id, trip, CostCategory.ACCOMMODATION, "Hotel", ReferenceType.ACCOMMODATION,
                UUID.randomUUID(), new CostAmount(new BigDecimal("1500"), null, null, null).inTripCurrency("EUR"), null,
                zahlungen, 0);
    }

    CostItemEntity entity(UUID id) {
        CostItemEntity entity = new CostItemEntity();
        entity.setId(id);
        entity.setTripId(trip);
        entity.setPosition(0);
        entity.setCategory(CostCategory.ACCOMMODATION);
        entity.setTitle("Hotel");
        entity.setCurrency("EUR");
        entity.setExchangeRate(BigDecimal.ONE);
        entity.setEstimate(new BigDecimal("1500.00"));
        entity.setCreatedAt(Instant.parse("2027-01-01T10:00:00Z"));
        return entity;
    }

    PaymentEntity zahlung(UUID costItemId, UUID id, String datum, String betrag) {
        PaymentEntity entity = new PaymentEntity();
        entity.setId(id);
        entity.setCostItemId(costItemId);
        entity.setDate(LocalDate.parse(datum));
        entity.setAmount(new BigDecimal(betrag));
        return entity;
    }

    CostItem positionMitZahlungen(UUID id, com.dmnkels.vacationplanner.budget.domain.Payment... zahlungen) {
        return CostItem.create(id, trip, CostCategory.ACCOMMODATION, "Hotel", ReferenceType.ACCOMMODATION,
                UUID.randomUUID(), new CostAmount(new BigDecimal("1500"), null, null, null).inTripCurrency("EUR"), null,
                List.of(zahlungen), 0);
    }

    com.dmnkels.vacationplanner.budget.domain.Payment zahlung(UUID id, UUID itemId, String betrag) {
        return new com.dmnkels.vacationplanner.budget.domain.Payment(id, itemId, LocalDate.of(2027, 2, 1),
                new BigDecimal(betrag), null, null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveSchreibtEineNeuePositionMitAllenIhrenZahlungen() {
        UUID itemId = UUID.randomUUID();
        when(jpa.findById(itemId)).thenReturn(Optional.empty());
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of());

        repository.save(position(itemId, "300", "1200"));

        ArgumentCaptor<CostItemEntity> gespeichert = ArgumentCaptor.forClass(CostItemEntity.class);
        verify(jpa).save(gespeichert.capture());
        assertThat(gespeichert.getValue().getId()).isEqualTo(itemId);
        assertThat(gespeichert.getValue().getTripId()).isEqualTo(trip);
        assertThat(gespeichert.getValue().getEstimate()).isEqualByComparingTo("1500.00");
        assertThat(gespeichert.getValue().getCreatedAt()).isNotNull();
        ArgumentCaptor<List<PaymentEntity>> zahlungen = ArgumentCaptor.forClass(List.class);
        verify(payments).saveAll(zahlungen.capture());
        assertThat(zahlungen.getValue()).hasSize(2).allMatch(z -> z.getCostItemId().equals(itemId));
        assertThat(zahlungen.getValue()).extracting(PaymentEntity::getAmount)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(new BigDecimal("300.00"), new BigDecimal("1200.00"));
        verify(payments, never()).deleteAll(anyList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveAendertBekannteZahlungenInIhrerZeileUndEntferntFehlende() {
        UUID itemId = UUID.randomUUID();
        UUID anzahlung = UUID.randomUUID();
        UUID restzahlung = UUID.randomUUID();
        UUID neu = UUID.randomUUID();
        when(jpa.findById(itemId)).thenReturn(Optional.of(entity(itemId)));
        PaymentEntity alteAnzahlung = zahlung(itemId, anzahlung, "2027-02-01", "300.00");
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of(alteAnzahlung,
                zahlung(itemId, restzahlung, "2027-04-01", "1200.00")));

        repository.save(positionMitZahlungen(itemId, zahlung(anzahlung, itemId, "350"), zahlung(neu, itemId, "1250")));

        verify(jpa).save(any(CostItemEntity.class));
        ArgumentCaptor<List<PaymentEntity>> gespeichert = ArgumentCaptor.forClass(List.class);
        verify(payments).saveAll(gespeichert.capture());
        // die Anzahlung ist dieselbe Zeile wie zuvor – nur mit neuem Betrag
        assertThat(gespeichert.getValue()).hasSize(2);
        assertThat(gespeichert.getValue().get(0)).isSameAs(alteAnzahlung);
        assertThat(alteAnzahlung.getAmount()).isEqualByComparingTo("350");
        assertThat(gespeichert.getValue().get(1).getId()).isEqualTo(neu);
        assertThat(gespeichert.getValue().get(1).getCostItemId()).isEqualTo(itemId);
        ArgumentCaptor<Iterable<PaymentEntity>> entfernt = ArgumentCaptor.forClass(Iterable.class);
        verify(payments).deleteAll(entfernt.capture());
        assertThat(entfernt.getValue()).extracting(PaymentEntity::getId).containsExactly(restzahlung);
    }

    @Test
    void findByTripIdOrdnetZahlungenNachDatum() {
        UUID itemId = UUID.randomUUID();
        CostItemEntity entity = entity(itemId);
        when(jpa.findByTripIdOrderByPositionAscCreatedAtAscIdAsc(trip)).thenReturn(List.of(entity));
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of(
                zahlung(itemId, UUID.randomUUID(), "2027-04-01", "1200.00"),
                zahlung(itemId, UUID.randomUUID(), "2027-02-01", "300.00")));

        List<CostItem> result = repository.findByTripId(trip);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).payments()).extracting(p -> p.date().toString()).containsExactly("2027-02-01", "2027-04-01");
        assertThat(result.get(0).amount().currency()).isEqualTo("EUR");
        assertThat(result.get(0).createdAt()).isEqualTo(Instant.parse("2027-01-01T10:00:00Z"));
        assertThat(result.get(0).referenceId()).isNull();
    }

    @Test
    void ohnePositionenKeineZahlungsAbfrage() {
        when(jpa.findByTripIdOrderByPositionAscCreatedAtAscIdAsc(trip)).thenReturn(List.of());

        assertThat(repository.findByTripId(trip)).isEmpty();
        verify(payments, never()).findByCostItemIdInOrderByDateAscIdAsc(anyList());
    }

    @Test
    void findByIdLiefertLeerOhneTreffer() {
        UUID itemId = UUID.randomUUID();
        when(jpa.findById(itemId)).thenReturn(Optional.empty());

        assertThat(repository.findById(itemId)).isEmpty();
        verify(payments, never()).findByCostItemIdInOrderByDateAscIdAsc(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveErsetztDieAnteileEinerPosition() {
        UUID itemId = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        UUID ben = UUID.randomUUID();
        CostItemEntity zeile = entity(itemId);
        when(jpa.findById(itemId)).thenReturn(Optional.of(zeile));
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of());
        CostItem mitAnteilen = CostItem.create(itemId, trip, CostCategory.ACCOMMODATION, "Doppelzimmer", ReferenceType.ACCOMMODATION,
                UUID.randomUUID(), new CostAmount(new BigDecimal("100"), null, null, null).inTripCurrency("EUR"), null,
                List.of(), 0, CostDistribution.shares(java.util.Map.of(anna, 2, ben, 1)));

        repository.save(mitAnteilen);

        // schreiben: Art an der Position, Anteile als eigene Zeilen – vorherige Zeilen werden zuerst entfernt
        assertThat(zeile.getSplitMode()).isEqualTo(SplitMode.SHARES);
        verify(shares).deleteByCostItemId(itemId);
        verify(shares).flush();
        ArgumentCaptor<List<CostItemShareEntity>> anteile = ArgumentCaptor.forClass(List.class);
        verify(shares).saveAll(anteile.capture());
        assertThat(anteile.getValue()).hasSize(2).allMatch(s -> s.getCostItemId().equals(itemId));
        assertThat(anteile.getValue()).extracting(CostItemShareEntity::getUserId).containsExactlyInAnyOrder(anna, ben);
        assertThat(anteile.getValue()).extracting(CostItemShareEntity::getWeight).containsExactlyInAnyOrder(2, 1);
    }

    @Test
    void einePositionOhneAnteileBleibtGleichmaessigUndSchreibtKeineAnteile() {
        UUID itemId = UUID.randomUUID();
        CostItemEntity zeile = entity(itemId);
        when(jpa.findById(itemId)).thenReturn(Optional.of(zeile));
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of());

        CostItem gespeichert = repository.save(positionMitZahlungen(itemId));

        assertThat(zeile.getSplitMode()).isEqualTo(SplitMode.EQUAL);
        verify(shares).deleteByCostItemId(itemId);
        verify(shares).saveAll(List.of());
        assertThat(gespeichert.distribution()).isEqualTo(CostDistribution.EQUAL);
    }

    @Test
    void findByIdLiefertGespeicherteAnteileAlsVerteilung() {
        UUID itemId = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        UUID ben = UUID.randomUUID();
        CostItemEntity zeile = entity(itemId);
        zeile.setSplitMode(SplitMode.SHARES);
        when(jpa.findById(itemId)).thenReturn(Optional.of(zeile));
        when(payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(itemId))).thenReturn(List.of());
        when(shares.findByCostItemIdIn(List.of(itemId)))
                .thenReturn(List.of(new CostItemShareEntity(itemId, ben, 1), new CostItemShareEntity(itemId, anna, 2)));

        CostItem gelesen = repository.findById(itemId).orElseThrow();

        assertThat(gelesen.distribution().mode()).isEqualTo(SplitMode.SHARES);
        assertThat(gelesen.distribution().weightsFor(List.of(anna, ben)).values()).containsExactly(2, 1);
        // Anteile ohne Zeile (Datenstand vor #27) gelten als gleichmäßig – nie ein Fehler beim Lesen.
        when(shares.findByCostItemIdIn(List.of(itemId))).thenReturn(List.of());
        assertThat(repository.findById(itemId).orElseThrow().distribution()).isEqualTo(CostDistribution.EQUAL);
    }
}
