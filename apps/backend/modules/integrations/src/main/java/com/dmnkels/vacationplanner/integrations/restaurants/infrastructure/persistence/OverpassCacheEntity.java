package com.dmnkels.vacationplanner.integrations.restaurants.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Zeile in {@code integrations.overpass_cache}: ein Umkreis mit seiner zuletzt geholten Trefferliste (V1301). */
@Entity
@Table(name = "overpass_cache", schema = "integrations")
public class OverpassCacheEntity {

    @Id
    @Column(name = "cache_key", length = 64, nullable = false)
    private String cacheKey;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "radius_m", nullable = false)
    private int radiusM;

    @Column(name = "zone_id", length = 64)
    private String zoneId;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Column(name = "payload", nullable = false, columnDefinition = "text")
    private String payload;

    public OverpassCacheEntity() {
    }

    public OverpassCacheEntity(String cacheKey, double latitude, double longitude, int radiusM, String zoneId,
                               Instant fetchedAt, String payload) {
        this.cacheKey = cacheKey;
        this.latitude = latitude;
        this.longitude = longitude;
        this.radiusM = radiusM;
        this.zoneId = zoneId;
        this.fetchedAt = fetchedAt;
        this.payload = payload;
    }

    public String getCacheKey() { return cacheKey; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public int getRadiusM() { return radiusM; }
    public String getZoneId() { return zoneId; }
    public Instant getFetchedAt() { return fetchedAt; }
    public String getPayload() { return payload; }
}
