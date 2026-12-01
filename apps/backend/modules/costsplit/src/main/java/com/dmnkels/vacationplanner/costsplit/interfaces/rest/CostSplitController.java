package com.dmnkels.vacationplanner.costsplit.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.SettlementPlanner;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.costsplit.application.CostSplitService;
import com.dmnkels.vacationplanner.costsplit.domain.CostSplitCalculator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Kostenverteilung einer Reise (#27): lesen darf jeder Teilnehmer (ADR-0007). Es gibt nichts zu schreiben – die
 * Anteile stehen an den Kostenpositionen, die Ausgaben bleiben Ausgaben.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/cost-split")
public class CostSplitController {
    private final CostSplitService service;
    private final TripAccess access;

    public CostSplitController(CostSplitService service, TripAccess access) {
        this.service = service;
        this.access = access;
    }

    /** Wer trägt was, wer hat schon gezahlt, was bleibt offen – und wie ausgeglichen wird. */
    @GetMapping
    public CostSplitResponse getCostSplit(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        CostSplitCalculator.Result result = service.split(tripId);
        LocalDate deadline = service.factsOf(tripId).startDate();
        return new CostSplitResponse(service.factsOf(tripId).currency(), service.today(),
                result.persons().stream().map(p -> new PersonResponse(p.userId(), p.share(), p.paid(), p.open(),
                        p.difference(), p.savingsTarget(), p.savingsRate(), deadline)).toList(),
                result.transfers().stream().map(t -> new TransferResponse(t.from(), t.to(), t.amount())).toList());
    }

    /**
     * @param savingsTarget Vorschlag für das Sparziel: was die Person noch aufbringen muss (Offenes plus noch
     *                      auszugleichender Betrag)
     * @param savingsRate   vorgeschlagene Monatsrate bis {@code savingsDeadline}; leer ohne Reisebeginn
     */
    public record PersonResponse(UUID userId, BigDecimal share, BigDecimal paid, BigDecimal open, BigDecimal difference,
                                 BigDecimal savingsTarget, BigDecimal savingsRate, LocalDate savingsDeadline) {
    }

    /** Ausgleich: {@code from} zahlt {@code amount} an {@code to}. */
    public record TransferResponse(UUID from, UUID to, BigDecimal amount) {
    }

    public record CostSplitResponse(String currency, LocalDate today, List<PersonResponse> persons,
                                    List<TransferResponse> transfers) {
    }
}
