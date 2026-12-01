package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ein Anteil einer Kostenposition (#27): {@code userId} trägt {@code weight} Teile der Position. */
public record ShareResponse(UUID userId, int weight) {
    public static List<ShareResponse> listOf(CostDistribution distribution) {
        return distribution.weights().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(en -> new ShareResponse(en.getKey(), en.getValue()))
                .toList();
    }
}
