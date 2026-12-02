package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.application.CostItemCommand;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.SplitMode;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * @param splitMode     {@code EQUAL} (Standard) oder {@code SHARES} – wie die Position auf die Teilnehmer verteilt wird (#27)
 * @param shares        Anteile je Teilnehmer bei {@code SHARES}: mindestens einer, Gewicht 1 bis 1000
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
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal estimate,

        @DecimalMin(value = "0", inclusive = false, message = "Der gebuchte Betrag muss größer als 0 sein.")
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal actual,

        @Size(min = 3, max = 3, message = "Währung als ISO-4217-Code, z. B. EUR.")
        @Pattern(regexp = "[A-Za-z]{3}", message = "Währung als ISO-4217-Code, z. B. EUR.")
        String currency,

        @DecimalMin(value = "0", inclusive = false, message = "Der Kurs muss größer als 0 sein.")
        BigDecimal exchangeRate,

        UUID bookedBy,

        @Valid
        @Size(max = CostItem.MAX_PAYMENTS, message = "Höchstens 20 Zahlungen je Position.")
        List<PaymentRequest> payments,
        SplitMode splitMode,
        @Size(max = MAX_SHARES, message = "Höchstens 50 Anteile je Position.")
        @Valid
        List<ShareRequest> shares) {
    /** Der Aufruf ohne Anteile: gleichmäßig verteilt. */
    public CostItemRequest(CostCategory category, String title, ReferenceType referenceType, UUID referenceId,
                           BigDecimal estimate, BigDecimal actual, String currency, BigDecimal exchangeRate,
                           UUID bookedBy, List<PaymentRequest> payments) {
        this(category, title, referenceType, referenceId, estimate, actual, currency, exchangeRate, bookedBy, payments, null, null);
    }

    /** Ausreichend für jede reale Reisegruppe; hält die Liste behandelbar. */
    public static final int MAX_SHARES = 50;

    public CostItemCommand toCommand() {
        List<CostItemCommand.PaymentCommand> paymentCommands = payments == null ? null
                : payments.stream().map(p -> new CostItemCommand.PaymentCommand(p.id(), p.date(), p.amount(), p.paidOn(), p.paidBy())).toList();
        return new CostItemCommand(category, title, referenceType, referenceId, estimate, actual, currency, exchangeRate,
                bookedBy, paymentCommands, distribution());
    }

    /** Anteile als Verteilung; gleiche Nutzer mehrfach übergeben ist ein Fehler (sonst wäre unklar, welcher zählt). */
    CostDistribution distribution() {
        SplitMode mode = splitMode == null ? SplitMode.EQUAL : splitMode;
        if (mode == SplitMode.EQUAL) {
            return CostDistribution.EQUAL;
        }
        Map<UUID, Integer> weights = new LinkedHashMap<>();
        for (ShareRequest share : shares == null ? List.<ShareRequest>of() : shares) {
            if (share.userId() == null || share.weight() == null) {
                throw new IllegalArgumentException("Ein Anteil braucht einen Teilnehmer und ein Gewicht.");
            }
            if (weights.put(share.userId(), share.weight()) != null) {
                throw new IllegalArgumentException("Für einen Teilnehmer ist nur ein Anteil möglich.");
            }
        }
        return CostDistribution.shares(weights);
    }

    /** Ein Anteil: {@code userId} trägt {@code weight} Teile der Position. */
    public record ShareRequest(
            @NotNull(message = "Der Anteil braucht einen Teilnehmer.") UUID userId,
            @NotNull @Min(value = 1, message = "Anteile sind ganze Zahlen von 1 bis 1000.")
            @Max(value = 1000, message = "Anteile sind ganze Zahlen von 1 bis 1000.") Integer weight) {
    }
}
