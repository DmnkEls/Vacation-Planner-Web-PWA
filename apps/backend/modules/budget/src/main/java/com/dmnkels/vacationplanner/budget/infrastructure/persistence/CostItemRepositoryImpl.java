package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import com.dmnkels.vacationplanner.budget.domain.CostAmount;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.CostItemRepository;
import com.dmnkels.vacationplanner.budget.domain.Payment;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CostItemRepositoryImpl implements CostItemRepository {

    private final CostItemJpaRepository jpa;
    private final PaymentJpaRepository payments;

    public CostItemRepositoryImpl(CostItemJpaRepository jpa, PaymentJpaRepository payments) {
        this.jpa = jpa;
        this.payments = payments;
    }

    @Override
    public Optional<CostItem> findById(UUID id) {
        return jpa.findById(id).map(entity -> toDomain(List.of(entity), payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(id))).get(0));
    }

    @Override
    public List<CostItem> findByTripId(UUID tripId) {
        List<CostItemEntity> entities = jpa.findByTripIdOrderByPositionAscCreatedAtAscIdAsc(tripId);
        if (entities.isEmpty()) {
            return List.of();
        }
        return toDomain(entities, payments.findByCostItemIdInOrderByDateAscIdAsc(entities.stream().map(CostItemEntity::getId).toList()));
    }

    @Override
    public long countByTripId(UUID tripId) {
        return jpa.countByTripId(tripId);
    }

    /**
     * Speichert die Position und gleicht ihre Zahlungen ab: bekannte Zahlungen behalten Id und Zeile (nur die
     * Felder ändern sich), neue kommen hinzu, fehlende verschwinden. Die Zeilen werden in Stelle geändert statt
     * gelöscht und neu geschrieben – die geladenen Zahlungen liegen sonst noch im Persistence-Kontext und
     * Hibernate würde sie nach dem Löschen als Update schreiben (0 Zeilen → Datenkonflikt).
     */
    @Override
    public CostItem save(CostItem item) {
        CostItemEntity entity = jpa.findById(item.id()).orElseGet(CostItemEntity::new);
        entity.setId(item.id());
        entity.setTripId(item.tripId());
        entity.setPosition(item.position());
        entity.setCategory(item.category());
        entity.setTitle(item.title());
        entity.setReferenceType(item.referenceType());
        entity.setReferenceId(item.referenceId());
        entity.setCurrency(item.amount().currency());
        entity.setExchangeRate(item.amount().exchangeRate());
        entity.setEstimate(item.amount().estimate());
        entity.setActual(item.amount().actual());
        entity.setBookedBy(item.bookedBy());
        entity.setCreatedAt(item.createdAt());
        jpa.save(entity);
        Map<UUID, PaymentEntity> rows = new HashMap<>();
        for (PaymentEntity row : payments.findByCostItemIdInOrderByDateAscIdAsc(List.of(item.id()))) {
            rows.put(row.getId(), row);
        }
        List<PaymentEntity> kept = new ArrayList<>();
        for (Payment payment : item.payments()) {
            PaymentEntity pe = rows.remove(payment.id());
            if (pe == null) {
                pe = new PaymentEntity();
                pe.setId(payment.id());
                pe.setCostItemId(item.id());
            }
            pe.setDate(payment.date());
            pe.setAmount(payment.amount());
            pe.setPaidOn(payment.paidOn());
            pe.setPaidBy(payment.paidBy());
            kept.add(pe);
        }
        if (!rows.isEmpty()) {
            payments.deleteAll(rows.values());
        }
        payments.saveAll(kept);
        return item;
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private static List<CostItem> toDomain(List<CostItemEntity> entities, List<PaymentEntity> paymentEntities) {
        Map<UUID, List<Payment>> byItem = new HashMap<>();
        for (PaymentEntity pe : paymentEntities) {
            byItem.computeIfAbsent(pe.getCostItemId(), key -> new ArrayList<>()).add(
                    new Payment(pe.getId(), pe.getCostItemId(), pe.getDate(), pe.getAmount(), pe.getPaidOn(), pe.getPaidBy()));
        }
        // Fälligkeitsreihenfolge wie die Abfrage: frühe Zahlung zuerst, am selben Tag nach Id (stabil über Neuladen).
        Comparator<Payment> order = Comparator.comparing(Payment::date).thenComparing(p -> p.id().toString());
        List<CostItem> result = new ArrayList<>(entities.size());
        for (CostItemEntity entity : entities) {
            List<Payment> itemPayments = byItem.getOrDefault(entity.getId(), List.of());
            if (itemPayments.size() > 1) {
                itemPayments = itemPayments.stream().sorted(order).toList();
            }
            result.add(new CostItem(entity.getId(), entity.getTripId(), entity.getCategory(), entity.getTitle(),
                    entity.getReferenceType(), entity.getReferenceId(),
                    new CostAmount(entity.getEstimate(), entity.getActual(), entity.getCurrency(), entity.getExchangeRate()),
                    entity.getBookedBy(), itemPayments, entity.getPosition(), entity.getCreatedAt()));
        }
        return result;
    }
}
