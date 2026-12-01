package com.dmnkels.vacationplanner.budget.application;

import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;
import com.dmnkels.vacationplanner.budget.domain.CostAmount;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.budget.domain.CostItemRepository;
import com.dmnkels.vacationplanner.budget.domain.Payment;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kostenpositionen je Reise (#26). Jede Änderung nennt die tripId: eine Position aus einer anderen Reise gilt als
 * „nicht vorhanden“ (schützt vor ID-Raten, ADR-0007). Beträge werden beim Speichern in Reiserwährung eingeordnet –
 * fehlende Währung heißt Reiserwährung, Fremdwährung braucht den erfassten Kurs.
 */
@Service
public class BudgetService {

    /** Ausreichend für jede realistische Reise; hält Listen und Summen behandelbar. */
    public static final int MAX_COST_ITEMS_PER_TRIP = 200;

    private final CostItemRepository items;
    private final TripFacts tripFacts;
    private final TripAccess access;

    public BudgetService(CostItemRepository items, TripFacts tripFacts, TripAccess access) {
        this.items = items;
        this.tripFacts = tripFacts;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<CostItem> list(UUID tripId) {
        return items.findByTripId(tripId);
    }

    @Transactional(readOnly = true)
    public BudgetSummary summary(UUID tripId) {
        return BudgetSummary.of(items.findByTripId(tripId));
    }

    @Transactional
    public CostItem add(UUID tripId, CostItemCommand cmd) {
        long count = items.countByTripId(tripId);
        if (count >= MAX_COST_ITEMS_PER_TRIP) {
            throw new IllegalStateException("Höchstens " + MAX_COST_ITEMS_PER_TRIP + " Kostenpositionen je Reise.");
        }
        CostItem item = CostItem.create(null, tripId, cmd.category(), cmd.title(), cmd.referenceType(),
                cmd.referenceId(), amount(tripId, cmd), bookedBy(tripId, cmd.bookedBy()),
                payments(tripId, null, cmd.payments()), nextPosition(tripId), distribution(tripId, cmd.distribution()));
        return items.save(item);
    }

    @Transactional
    public CostItem update(UUID tripId, UUID itemId, CostItemCommand cmd) {
        CostItem existing = requireItem(tripId, itemId);
        return items.save(existing.withDetails(cmd.category(), cmd.title(), cmd.referenceType(), cmd.referenceId(),
                amount(tripId, cmd), bookedBy(tripId, cmd.bookedBy()),
                payments(tripId, existing, cmd.payments()), distribution(tripId, cmd.distribution())));
    }

    /**
     * Nächste Position der Reise: höchste vergebene Position plus eins (0 bei leerer Reise). Die Anzahl würde nach
     * dem Löschen einer mittleren Position eine schon vergebene Position noch einmal vergeben.
     */
    private int nextPosition(UUID tripId) {
        return items.findByTripId(tripId).stream().mapToInt(CostItem::position).max().orElse(-1) + 1;
    }

    @Transactional
    public void remove(UUID tripId, UUID itemId) {
        requireItem(tripId, itemId);
        items.deleteById(itemId);
    }

    /** Räumt beim Löschen einer Reise auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        items.deleteByTripId(tripId);
    }

    /**
     * Zahlungen als Fristen für die Fristenliste (#22), früheste zuerst – auch die bezahlten, damit die Liste sie als
     * erledigt zeigen kann: Der Bezahltag kommt als {@code doneOn} mit. Bezug ist die Id der Zahlung, denn eine
     * Position kann mehrere haben.
     */
    @Transactional(readOnly = true)
    public List<TripDeadlines.TripDeadline> deadlines(UUID tripId) {
        List<TripDeadlines.TripDeadline> deadlines = new ArrayList<>();
        for (CostItem item : items.findByTripId(tripId)) {
            for (Payment payment : item.payments()) {
                deadlines.add(new TripDeadlines.TripDeadline(payment.date(), BudgetDeadlines.KIND, payment.id(),
                        item.title(), item.amount().toTripCurrency(payment.amount()), payment.paidOn()));
            }
        }
        deadlines.sort(Comparator.comparing(TripDeadlines.TripDeadline::dueOn)
                .thenComparing(TripDeadlines.TripDeadline::title));
        return deadlines;
    }

    private CostItem requireItem(UUID tripId, UUID itemId) {
        return items.findById(itemId).filter(item -> item.tripId().equals(tripId))
                .orElseThrow(() -> new CostItemNotFoundException(itemId));
    }

    private CostAmount amount(UUID tripId, CostItemCommand cmd) {
        return new CostAmount(cmd.estimate(), cmd.actual(), cmd.currency(), cmd.exchangeRate())
                .inTripCurrency(tripFacts.factOfOrDefault(tripId).currency());
    }

    /** Anteile (#27) dürfen nur Teilnehmer der Reise tragen – sonst ließe sich Fremden Geld zuschreiben. */
    private CostDistribution distribution(UUID tripId, CostDistribution distribution) {
        if (distribution == null) {
            return CostDistribution.EQUAL;
        }
        for (UUID user : distribution.weights().keySet()) {
            if (access.roleOf(tripId, user).isEmpty()) {
                throw new IllegalArgumentException("Anteile müssen Teilnehmer der Reise sein.");
            }
        }
        return distribution;
    }

    private UUID bookedBy(UUID tripId, UUID userId) {
        if (userId != null && access.roleOf(tripId, userId).isEmpty()) {
            throw new IllegalArgumentException("„Gebucht von“ muss ein Teilnehmer der Reise sein.");
        }
        return userId;
    }

    /**
     * Zahlungen einer Position: neue tragen keine Id, bekannte behalten ihre – eine Id, die nicht zu dieser Position
     * gehört, oder eine doppelt übergebene Id ist ein Fehler (sonst ließe sich fremder Datenstand überschreiben).
     */
    private List<Payment> payments(UUID tripId, CostItem existing, List<CostItemCommand.PaymentCommand> cmds) {
        if (cmds == null || cmds.isEmpty()) {
            return List.of();
        }
        if (cmds.size() > CostItem.MAX_PAYMENTS) {
            throw new IllegalStateException("Höchstens " + CostItem.MAX_PAYMENTS + " Zahlungen je Position.");
        }
        Map<UUID, Payment> known = new HashMap<>();
        if (existing != null) {
            existing.payments().forEach(payment -> known.put(payment.id(), payment));
        }
        Set<UUID> seen = new HashSet<>();
        List<Payment> result = new ArrayList<>();
        for (CostItemCommand.PaymentCommand cmd : cmds) {
            UUID id;
            if (cmd.id() == null) {
                id = UUID.randomUUID();
            } else {
                if (!known.containsKey(cmd.id()) || !seen.add(cmd.id())) {
                    throw new IllegalArgumentException("Eine übergebene Zahlung gehört nicht zu dieser Position.");
                }
                id = cmd.id();
            }
            if (cmd.paidBy() != null && access.roleOf(tripId, cmd.paidBy()).isEmpty()) {
                throw new IllegalArgumentException("„Bezahlt von“ muss ein Teilnehmer der Reise sein.");
            }
            result.add(new Payment(id, null, cmd.date(), cmd.amount(), cmd.paidOn(), cmd.paidBy()));
        }
        return result;
    }
}
