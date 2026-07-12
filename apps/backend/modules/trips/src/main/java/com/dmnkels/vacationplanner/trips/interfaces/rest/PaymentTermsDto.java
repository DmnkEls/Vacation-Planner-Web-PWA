package com.dmnkels.vacationplanner.trips.interfaces.rest;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PaymentTermsDto(
        BigDecimal depositAmount,
        BigDecimal depositPercent,
        LocalDate depositDueDate,
        BigDecimal balanceAmount,
        LocalDate balanceDueDate) {
}
