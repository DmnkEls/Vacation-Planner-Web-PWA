package com.dmnkels.vacationplanner.expenses.interfaces.rest;

import java.math.BigDecimal;
import java.util.UUID;

/** Saldo eines Nutzers: positiv = bekommt Geld zurück, negativ = schuldet Geld. */
public record BalanceResponse(UUID userId, BigDecimal balance) {
}
