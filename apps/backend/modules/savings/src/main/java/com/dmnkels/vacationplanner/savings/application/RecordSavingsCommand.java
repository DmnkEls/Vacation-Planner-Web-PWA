package com.dmnkels.vacationplanner.savings.application;

import java.math.BigDecimal;
import java.util.UUID;

public record RecordSavingsCommand(UUID planId, UUID userId, BigDecimal amount) {
}
