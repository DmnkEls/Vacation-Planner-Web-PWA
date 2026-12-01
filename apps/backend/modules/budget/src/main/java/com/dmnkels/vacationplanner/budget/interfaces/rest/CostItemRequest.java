package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.application.CostItemCommand;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Kostenposition beim Anlegen und Ersetzen – ersetzt alle Details inklusive der Zahlungen.
 *
 * @param estimate      Soll-Betrag in {@code currency}: die geschätzten Kosten vor der Buchung
 * @param actual        Ist-Betrag in {@code currency}: der echte Preis nach der Buchung; sobald gesetzt, zählt er
 * @param currency      ISO-4217-Code; leer = Reiserwährung
 * @param exchangeRate  1 {@code currency} = ? Reiserwährung; Pflicht bei Fremdwährung
 * @param referenceType {@code ACCOMMODATION}, {@code ROUTE} oder {@code ACTIVITY}; gehört zusammen mit {@code referenceId}
 * @param referenceId   Id der Unterkunfts-Option, Strecke bzw. Aktivität
 * @param bookedBy      Nutzer-ID, die gebucht hat; nur zusammen mit {@code actual}
 * @param payments      An- und Restzahlungen der Position; Zahlungen, die fehlen, entfallen
 */
public record CostItemRequest(
        @NotNull(message = "Die Kategorie fehlt.")
        CostCategory category,

        @NotBlank(message = "Der Titel fehlt.")
        @Size(max = 255, message = "Der Titel darf höchstens 255 Zeichen lang sein.")
        String title,

        ReferenceType referenceType,

        UUID referenceId,

        @DecimalMin(value = "0", inclusive = false, message = "Der geschätzte Betrag muss größer als 0 sein.")
        BigDecimal estimate,

        @DecimalMin(value = "0", inclusive = false, message = "Der gebuchte Betrag muss größer als 0 sein.")
        BigDecimal actual,

        @Size(min = 3, max = 3, message = "Währung als ISO-4217-Code, z. B. EUR.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Währung als ISO-4217-Code, z. B. EUR.")
        String currency,

        @DecimalMin(value = "0", inclusive = false, message = "Der Kurs muss größer als 0 sein.")
        BigDecimal exchangeRate,

        UUID bookedBy,

        @Valid
        @Size(max = CostItem.MAX_PAYMENTS, message = "Höchstens 20 Zahlungen je Position.")
        List<PaymentRequest> payments) {

    public CostItemCommand toCommand() {
        List<CostItemCommand.PaymentCommand> paymentCommands = payments == null ? null
                : payments.stream().map(p -> new CostItemCommand.PaymentCommand(p.id(), p.date(), p.amount(), p.paidOn(), p.paidBy())).toList();
        return new CostItemCommand(category, title, referenceType, referenceId, estimate, actual, currency, exchangeRate,
                bookedBy, paymentCommands);
    }
}
