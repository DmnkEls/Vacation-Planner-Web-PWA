package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "trips", schema = "trips")
public class TripEntity {

    @Id
    private UUID id;

    private String title;
    private String destination;
    private LocalDate startDate;
    private LocalDate endDate;
    private String status;
    private String currency;
    private UUID organizerId;
    private Double latitude;
    private Double longitude;

    @Version
    private Long version;

    @Embedded
    private PaymentTermsEmbeddable paymentTerms;

    public TripEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public UUID getOrganizerId() { return organizerId; }
    public void setOrganizerId(UUID organizerId) { this.organizerId = organizerId; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public PaymentTermsEmbeddable getPaymentTerms() { return paymentTerms; }
    public void setPaymentTerms(PaymentTermsEmbeddable paymentTerms) { this.paymentTerms = paymentTerms; }
}
