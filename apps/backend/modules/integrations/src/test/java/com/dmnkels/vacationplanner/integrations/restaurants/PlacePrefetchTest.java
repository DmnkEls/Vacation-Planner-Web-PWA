package com.dmnkels.vacationplanner.integrations.restaurants;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripPlaces;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Vorabholen: Reiseziel und geplante Unterkünfte, nicht für vergangene Reisen, mit Obergrenze je Lauf. */
class PlacePrefetchTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);

    final AtomicInteger foodCalls = new AtomicInteger();
    final List<String> keys = new ArrayList<>();

    final RestaurantService restaurants = new RestaurantService(new OverpassClient() {
        @Override public String fetchFood(double lat, double lon, int radiusM) {
            foodCalls.incrementAndGet();
            return "{\"elements\":[]}";
        }
        @Override public String fetchSights(double lat, double lon, int radiusM) { return "{\"elements\":[]}"; }
        @Override public String fetchCountry(double lat, double lon) { throw new UnsupportedOperationException(); }
    }, new OverpassParser(), (lat, lon) -> "UTC", new MapCache(), JsonMapper.builder().build(), CLOCK, Runnable::run);

    record Trip(UUID id, LocalDate start, LocalDate end, TripFacts.Destination destination) {
    }

    static TripFacts facts(Trip... trips) {
        return new TripFacts() {
            @Override public Optional<TripFact> factOf(UUID id) {
                return List.of(trips).stream().filter(t -> t.id().equals(id)).findFirst()
                        .map(t -> new TripFact("EUR", t.start(), t.end()));
            }
            @Override public List<UUID> allTripIds() { return List.of(trips).stream().map(Trip::id).toList(); }
            @Override public Optional<Destination> destinationOf(UUID id) {
                return List.of(trips).stream().filter(t -> t.id().equals(id)).findFirst().map(Trip::destination);
            }
        };
    }

    PlacePrefetch prefetch(TripFacts facts, TripPlaces places, int max) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory(places == null ? Map.of() : Map.of("p", places));
        return new PlacePrefetch(restaurants, facts, beans.getBeanProvider(TripPlaces.class), CLOCK, true, max, 30);
    }

    @Test
    void holtZielUndUnterkuenfteAberNichtDieVergangenheit() {
        UUID upcoming = UUID.randomUUID();
        UUID past = UUID.randomUUID();
        TripFacts facts = facts(
                new Trip(upcoming, LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 27), new TripFacts.Destination(38.7167, -9.1333)),
                new Trip(past, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 8), new TripFacts.Destination(48.2, 16.37)));
        TripPlaces places = id -> id.equals(upcoming) ? List.of(new TripPlaces.Spot(38.7100, -9.1400)) : List.of();

        int started = prefetch(facts, places, 10).prefetch();

        assertThat(started).as("Ziel + eine Unterkunft, je Restaurants und Orte").isEqualTo(4);
        assertThat(foodCalls.get()).isEqualTo(2);
        assertThat(prefetch(facts, places, 10).prefetch()).as("zweiter Lauf: alles schon im Speicher").isZero();
    }

    @Test
    void obergrenzeJeLaufUndOhneKoordinatenNichts() {
        TripFacts facts = facts(
                new Trip(UUID.randomUUID(), null, null, new TripFacts.Destination(38.7167, -9.1333)),
                new Trip(UUID.randomUUID(), null, null, new TripFacts.Destination(48.2, 16.37)),
                new Trip(UUID.randomUUID(), null, null, new TripFacts.Destination(41.9, 12.5)));

        assertThat(prefetch(facts, null, 2).prefetch()).as("zwei Orte à zwei Abfragen, dann Schluss").isEqualTo(2);
        assertThat(prefetch(facts, null, 2).prefetch()).isEqualTo(2);
        assertThat(prefetch(facts, null, 2).prefetch()).isEqualTo(2);
        assertThat(prefetch(facts, null, 2).prefetch()).isZero();
    }

    static final class MapCache implements PlaceCacheRepository {
        final Map<String, PlaceCacheEntry> entries = new java.util.HashMap<>();
        @Override public Optional<PlaceCacheEntry> find(String key) { return Optional.ofNullable(entries.get(key)); }
        @Override public void save(PlaceCacheEntry entry) { entries.put(entry.key(), entry); }
        @Override public void deleteOlderThan(Instant before) { entries.values().removeIf(e -> e.fetchedAt().isBefore(before)); }
    }
}
