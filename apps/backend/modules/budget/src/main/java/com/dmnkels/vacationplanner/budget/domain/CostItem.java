package com.dmnkels.vacationplanner.budget.domain;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.Money;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Kostenposition einer Reise (#26): Betrag mit Soll und Ist, wahlweise Bezug zu Unterkunft, Strecke oder Aktivität
 * sowie die Zahlungen darauf. Aus den Zahlungen folgen offener Betrag und nächste Fälligkeit – hier gerechnet, damit
 * Frontend und Fristenliste (#22) dieselben Zahlen sehen.
 */
public record CostItem(UUID id, UUID tripId, CostCategory category, String title, ReferenceType referenceType,
                       UUID referenceId, CostAmount amount, UUID bookedBy, List<Payment> payments, int position,
                       Instant createdAt, CostDistribution distribution) {
    /** Position ohne Anteile – gleichmäßig auf alle Teilnehmer (der Standard vor #27). */
    public CostItem(UUID id, UUID tripId, CostCategory category, String title, ReferenceType referenceType,
                    UUID referenceId, CostAmount amount, UUID bookedBy, List<Payment> payments, int position,
                    Instant createdAt) {
        this(id, tripId, category, title, referenceType, referenceId, amount, bookedBy, payments, position, createdAt,
                CostDistribution.EQUAL);
    }

    public static final int MAX_PAYMENTS = 20;

    public CostItem {
        if (id == null) {
            throw new IllegalArgumentException("Die Position braucht eine Id.");
        }
        if (tripId == null) {
            throw new IllegalArgumentException("Die Position braucht eine Reise.");
        }
        if (category == null) {
            throw new IllegalArgumentException("Die Kategorie fehlt.");
        }
        title = title == null ? "" : title.trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Die Position braucht einen Titel.");
        }
        if (title.length() > 255) {
            throw new IllegalArgumentException("Der Titel darf höchstens 255 Zeichen lang sein.");
        }
        if ((referenceType == null) != (referenceId == null)) {
            throw new IllegalArgumentException("Ein Bezug zu Unterkunft, Strecke oder Aktivität braucht die Id des Eintrags.");
        }
        if (amount == null) {
            throw new IllegalArgumentException("Der Betrag fehlt.");
        }
        if (bookedBy != null && !amount.isBooked()) {
            throw new IllegalArgumentException("„Gebucht von“ gehört zu einer gebuchten Position mit Ist-Betrag.");
        }
        payments = payments == null ? List.of() : List.copyOf(payments);
        distribution = distribution == null ? CostDistribution.EQUAL : distribution;
        if (payments.size() > MAX_PAYMENTS) {
            throw new IllegalStateException("Höchstens 20 Zahlungen je Position.");
        }
        if (payments.stream().anyMatch(p -> !id.equals(p.costItemId()))) {
            throw new IllegalArgumentException("Eine Zahlung gehört zu einer anderen Position.");
        }
    }

    public static CostItem create(UUID id, UUID tripId, CostCategory category, String title, ReferenceType referenceType,
                                  UUID referenceId, CostAmount amount, UUID bookedBy, List<Payment> payments,
                                  int position, CostDistribution distribution) {
        UUID itemId = id == null ? UUID.randomUUID() : id;
        List<Payment> owned = payments == null ? List.of()
                : payments.stream().map(p -> new Payment(p.id(), itemId, p.date(), p.amount(), p.paidOn(), p.paidBy())).toList();
        return new CostItem(itemId, tripId, category, title, referenceType, referenceId, amount, bookedBy, owned,
                position, Instant.now(), distribution);
    }

    /** Wie {@link #create(UUID, UUID, CostCategory, String, ReferenceType, UUID, CostAmount, UUID, List, int, CostDistribution)}
     * mit gleichmäßiger Verteilung – der Aufruf ohne Anteile. */
    public static CostItem create(UUID id, UUID tripId, CostCategory category, String title, ReferenceType referenceType,
                                  UUID referenceId, CostAmount amount, UUID bookedBy, List<Payment> payments, int position) {
        return create(id, tripId, category, title, referenceType, referenceId, amount, bookedBy, payments, position,
                CostDistribution.EQUAL);
    }

    /** Ändert Inhalt und Zahlungen; Id, Reise, Position und Anlegezeitpunkt bleiben. */
    public CostItem withDetails(CostCategory newCategory, String newTitle, ReferenceType newReferenceType,
                                UUID newReferenceId, CostAmount newAmount, UUID newBookedBy, List<Payment> newPayments,
                                CostDistribution newDistribution) {
        List<Payment> owned = newPayments == null ? List.of()
                : newPayments.stream().map(p -> new Payment(p.id(), id, p.date(), p.amount(), p.paidOn(), p.paidBy())).toList();
        return new CostItem(id, tripId, newCategory, newTitle, newReferenceType, newReferenceId, newAmount, newBookedBy,
                owned, position, createdAt, newDistribution);
    }

    /** Wie {@link #withDetails(CostCategory, String, ReferenceType, UUID, CostAmount, UUID, List, CostDistribution)} –
     * die Verteilung bleibt, wie sie ist. */
    public CostItem withDetails(CostCategory newCategory, String newTitle, ReferenceType newReferenceType,
                                UUID newReferenceId, CostAmount newAmount, UUID newBookedBy, List<Payment> newPayments) {
        return withDetails(newCategory, newTitle, newReferenceType, newReferenceId, newAmount, newBookedBy, newPayments,
                distribution);
    }

    public boolean isBooked() {
        return amount.isBooked();
    }

    /**
     * Bisher geleistete Zahlungen in Reiserwährung – auch was über den Betrag hinausgezahlt wurde. Die Zahlungen
     * werden zuerst in der Währung der Position summiert und dann einmal umgerechnet: einzeln gerundet ließen zwei
     * Teilzahlungen, die zusammen den Betrag ergeben, sonst einen Cent offen.
     */
    public Money paidInTripCurrency() {
        BigDecimal sum = BigDecimal.ZERO;
        for (Payment payment : payments) {
            if (payment.isPaid()) {
                sum = sum.add(payment.amount());
            }
        }
        return Money.of(amount.toTripCurrency(sum));
    }

    public Money effectiveInTripCurrency() {
        return Money.of(amount.effectiveInTripCurrency());
    }

    /** Was noch zu zahlen ist: nie negativ, auch wenn mehr gezahlt wurde als die Position kostet. */
    public Money openInTripCurrency() {
        Money open = effectiveInTripCurrency().minus(paidInTripCurrency());
        return open.isNegative() ? Money.ZERO : open;
    }

    /** Frühestes Datum einer noch offenen Zahlung; leer, wenn nichts mehr fällig ist. */
    public LocalDate nextDueDate() {
        return payments.stream().filter(p -> !p.isPaid()).map(Payment::date).min(Comparator.naturalOrder()).orElse(null);
    }

    /** Summe der offenen Zahlungen am Tag der nächsten Fälligkeit in Reiserwährung; leer ohne nächste Fälligkeit. */
    public BigDecimal nextDueAmountInTripCurrency() {
        LocalDate next = nextDueDate();
        if (next == null) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (Payment payment : payments) {
            if (!payment.isPaid() && next.equals(payment.date())) {
                sum = sum.add(payment.amount()); // in der Währung der Position summieren, einmal umrechnen
            }
        }
        return amount.toTripCurrency(sum);
    }

}
