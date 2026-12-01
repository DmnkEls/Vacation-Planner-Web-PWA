package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentJpaRepository extends JpaRepository<PaymentEntity, UUID> {

    List<PaymentEntity> findByCostItemIdInOrderByDateAscIdAsc(List<UUID> costItemIds);
}
