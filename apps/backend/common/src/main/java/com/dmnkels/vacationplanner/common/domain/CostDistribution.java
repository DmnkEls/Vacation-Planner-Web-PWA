package com.dmnkels.vacationplanner.common.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Verteilung einer Kostenposition auf die Teilnehmer (#27): {@link SplitMode#EQUAL} kennt keine Anteile – es zählen
 * die Teilnehmer der Reise zum Rechenzeitpunkt; {@link SplitMode#SHARES} trägt je Nutzer ein Gewicht von 1 bis
 * {@value #MAX_WEIGHT} (z. B. 2 : 1 : 1). Unveränderlich; Anteile sind nach Nutzern sortiert, damit gleiche Eingaben
 * gleich gespeichert und verglichen werden.
 */
public record CostDistribution(SplitMode mode, Map<UUID, Integer> weights) {
    public static final int MAX_WEIGHT = 1_000;
    public static final CostDistribution EQUAL = new CostDistribution(SplitMode.EQUAL, Map.of());

    public CostDistribution {
        mode = mode == null ? SplitMode.EQUAL : mode;
        weights = normalize(weights);
        if (mode == SplitMode.SHARES && weights.isEmpty()) {
            throw new IllegalArgumentException("Bei Anteilen braucht mindestens ein Teilnehmer ein Gewicht.");
        }
        weights.forEach((user, weight) -> {
            if (weight == null || weight < 1 || weight > MAX_WEIGHT) {
                throw new IllegalArgumentException("Anteile sind ganze Zahlen von 1 bis " + MAX_WEIGHT + ".");
            }
        });
    }

    /** Gleichmäßig auf alle. */
    public static CostDistribution equal() {
        return EQUAL;
    }

    /** Nach Anteilen; {@code weights} ordnet Nutzer ihrem Gewicht zu, ein Gewicht 0 nimmt den Nutzer heraus. */
    public static CostDistribution shares(Map<UUID, Integer> weights) {
        Map<UUID, Integer> kept = new LinkedHashMap<>();
        if (weights != null) {
            weights.forEach((user, weight) -> {
                if (weight != null && weight > 0) {
                    kept.put(user, weight);
                }
            });
        }
        return new CostDistribution(SplitMode.SHARES, kept);
    }

    private static Map<UUID, Integer> normalize(Map<UUID, Integer> weights) {
        if (weights == null || weights.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> sorted = new java.util.TreeMap<>();
        weights.forEach(sorted::put);
        return java.util.Collections.unmodifiableMap(sorted);
    }

    /**
     * Die Gewichte in der Reihenfolge der übergebenen Personen – bei gleichmäßiger Verteilung je 1. Personen ohne
     * Anteil (Gewicht 0 oder nicht in den Anteilen) werden ausgelassen; das Ergebnis ist leer, wenn niemand trägt.
     */
    public record Weights(List<UUID> users, List<Integer> values) {
        public boolean isEmpty() {
            return users.isEmpty();
        }
    }

    public Weights weightsFor(List<UUID> participants) {
        List<UUID> users = new java.util.ArrayList<>();
        List<Integer> values = new java.util.ArrayList<>();
        for (UUID user : participants == null ? List.<UUID>of() : participants) {
            int weight = mode == SplitMode.EQUAL ? 1 : weights.getOrDefault(user, 0);
            if (weight > 0) {
                users.add(user);
                values.add(weight);
            }
        }
        return new Weights(List.copyOf(users), List.copyOf(values));
    }

    /** Anteil-Text „2 : 1 : 1“ in der Reihenfolge der Personen; bei gleichmäßig leer. */
    public String describe(List<UUID> participants) {
        Weights w = weightsFor(participants);
        if (mode == SplitMode.EQUAL) {
            return "";
        }
        return String.join(" : ", w.values().stream().map(String::valueOf).toList());
    }
}
