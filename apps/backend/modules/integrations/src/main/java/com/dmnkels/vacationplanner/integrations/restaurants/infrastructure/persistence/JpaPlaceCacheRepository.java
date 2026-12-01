package com.dmnkels.vacationplanner.integrations.restaurants.infrastructure.persistence;

import com.dmnkels.vacationplanner.integrations.restaurants.Place;
import com.dmnkels.vacationplanner.integrations.restaurants.PlaceCacheEntry;
import com.dmnkels.vacationplanner.integrations.restaurants.PlaceCacheRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Zwischenspeicher in Postgres (Schema {@code integrations}); die Trefferliste liegt als JSON in der Spalte payload. */
@Repository
public class JpaPlaceCacheRepository implements PlaceCacheRepository {

    private static final TypeReference<List<Place>> PLACES = new TypeReference<>() {
    };
    /** Über so viele Tage bleibt ein Eintrag nach dem letzten Abruf stehen, dann räumt das nächste Speichern ihn weg. */
    private static final Duration RETENTION = Duration.ofDays(30);

    private final OverpassCacheJpaRepository jpa;
    private final ObjectMapper json;

    public JpaPlaceCacheRepository(OverpassCacheJpaRepository jpa, ObjectMapper json) {
        this.jpa = jpa;
        this.json = json;
    }

    @Override
    public Optional<PlaceCacheEntry> find(String key) {
        return jpa.findById(key).map(this::toEntry);
    }

    @Override
    @Transactional
    public void save(PlaceCacheEntry entry) {
        jpa.save(new OverpassCacheEntity(entry.key(), entry.latitude(), entry.longitude(), entry.radiusM(),
                entry.zoneId(), entry.fetchedAt(), write(entry.places())));
        // Aufräumen bei jeder Schreibung: veraltete Umkreise sammeln sich sonst über Jahre
        jpa.deleteOlderThan(entry.fetchedAt().minus(RETENTION));
    }

    @Override
    @Transactional
    public void deleteOlderThan(Instant before) {
        jpa.deleteOlderThan(before);
    }

    private PlaceCacheEntry toEntry(OverpassCacheEntity entity) {
        return new PlaceCacheEntry(entity.getCacheKey(), entity.getLatitude(), entity.getLongitude(),
                entity.getRadiusM(), entity.getZoneId(), entity.getFetchedAt(), read(entity.getPayload()));
    }

    private String write(List<Place> places) {
        try {
            return json.writeValueAsString(places);
        } catch (Exception e) {
            throw new IllegalStateException("Trefferliste lässt sich nicht speichern.", e);
        }
    }

    private List<Place> read(String payload) {
        try {
            return json.readValue(payload, PLACES);
        } catch (Exception e) {
            throw new IllegalStateException("Gespeicherte Trefferliste ist nicht lesbar.", e);
        }
    }
}
