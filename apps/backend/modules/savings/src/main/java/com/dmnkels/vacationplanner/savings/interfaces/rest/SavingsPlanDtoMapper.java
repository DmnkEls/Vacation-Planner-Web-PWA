package com.dmnkels.vacationplanner.savings.interfaces.rest;

import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import org.mapstruct.Mapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Mapper
public interface SavingsPlanDtoMapper {

    default SavingsPlanResponse toResponse(SavingsPlan plan) {
        if (plan == null) {
            return null;
        }
        BigDecimal remaining = plan.remaining();
        double progress = plan.getTargetAmount().signum() == 0 ? 0.0
                : plan.getSavedAmount().divide(plan.getTargetAmount(), 4, java.math.RoundingMode.HALF_UP).doubleValue();
        return new SavingsPlanResponse(
                plan.getId(),
                plan.getTripId(),
                plan.getUserId(),
                plan.getTargetAmount(),
                plan.getDeadline(),
                plan.getMonthlyRate(),
                plan.getCurrency(),
                plan.getSavedAmount(),
                remaining,
                progress,
                plan.getSavedAmount().compareTo(plan.getTargetAmount()) >= 0);
    }

    default List<SavingsPlanResponse> toResponseList(List<SavingsPlan> plans) {
        if (plans == null) {
            return List.of();
        }
        return plans.stream().map(this::toResponse).toList();
    }
}
