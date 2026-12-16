package com.dmnkels.vacationplanner.itinerary.infrastructure.persistence;

import com.dmnkels.vacationplanner.itinerary.domain.CarKind;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Strecken werden mit ihrer Wanduhrzeit und ihrem Offset gespeichert – „09:35 Uhr in Hamburg“ bleibt
 * „09:35 Uhr in Hamburg“, egal in welcher Zeitzone der Server oder der Leser gerade steckt.
 */
@Entity
@Table(name = "routes", schema = "itinerary")
public class RouteEntity {

    @Id
    private UUID id;
    private UUID tripId;
    @Enumerated(EnumType.STRING)
    private TravelMode mode;
    @Enumerated(EnumType.STRING)
    private CarKind carKind;
    private String fromCode;
    private String fromName;
    private String fromCity;
    private BigDecimal fromLatitude;
    private BigDecimal fromLongitude;
    private boolean fromResolved;
    private String toCode;
    private String toName;
    private String toCity;
    private BigDecimal toLatitude;
    private BigDecimal toLongitude;
    private boolean toResolved;
    private LocalDateTime departureLocal;
    private String departureOffset;
    private LocalDateTime arrivalLocal;
    private String arrivalOffset;
    private String number;
    private String bookingReference;
    private String seat;
    private String luggage;
    private BigDecimal costAmount;
    private String costCurrency;
    private BigDecimal costExchangeRate;
    private String link;
    private String notes;
    private Instant createdAt;

    public RouteEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public TravelMode getMode() { return mode; }
    public void setMode(TravelMode mode) { this.mode = mode; }
    public CarKind getCarKind() { return carKind; }
    public void setCarKind(CarKind carKind) { this.carKind = carKind; }
    public String getFromCode() { return fromCode; }
    public void setFromCode(String fromCode) { this.fromCode = fromCode; }
    public String getFromName() { return fromName; }
    public void setFromName(String fromName) { this.fromName = fromName; }
    public String getFromCity() { return fromCity; }
    public void setFromCity(String fromCity) { this.fromCity = fromCity; }
    public BigDecimal getFromLatitude() { return fromLatitude; }
    public void setFromLatitude(BigDecimal fromLatitude) { this.fromLatitude = fromLatitude; }
    public BigDecimal getFromLongitude() { return fromLongitude; }
    public void setFromLongitude(BigDecimal fromLongitude) { this.fromLongitude = fromLongitude; }
    public boolean isFromResolved() { return fromResolved; }
    public void setFromResolved(boolean fromResolved) { this.fromResolved = fromResolved; }
    public String getToCode() { return toCode; }
    public void setToCode(String toCode) { this.toCode = toCode; }
    public String getToName() { return toName; }
    public void setToName(String toName) { this.toName = toName; }
    public String getToCity() { return toCity; }
    public void setToCity(String toCity) { this.toCity = toCity; }
    public BigDecimal getToLatitude() { return toLatitude; }
    public void setToLatitude(BigDecimal toLatitude) { this.toLatitude = toLatitude; }
    public BigDecimal getToLongitude() { return toLongitude; }
    public void setToLongitude(BigDecimal toLongitude) { this.toLongitude = toLongitude; }
    public boolean isToResolved() { return toResolved; }
    public void setToResolved(boolean toResolved) { this.toResolved = toResolved; }
    public LocalDateTime getDepartureLocal() { return departureLocal; }
    public void setDepartureLocal(LocalDateTime departureLocal) { this.departureLocal = departureLocal; }
    public String getDepartureOffset() { return departureOffset; }
    public void setDepartureOffset(String departureOffset) { this.departureOffset = departureOffset; }
    public LocalDateTime getArrivalLocal() { return arrivalLocal; }
    public void setArrivalLocal(LocalDateTime arrivalLocal) { this.arrivalLocal = arrivalLocal; }
    public String getArrivalOffset() { return arrivalOffset; }
    public void setArrivalOffset(String arrivalOffset) { this.arrivalOffset = arrivalOffset; }
    public String getNumber() { return number; }
    public void setNumber(String number) { this.number = number; }
    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }
    public String getSeat() { return seat; }
    public void setSeat(String seat) { this.seat = seat; }
    public String getLuggage() { return luggage; }
    public void setLuggage(String luggage) { this.luggage = luggage; }
    public BigDecimal getCostAmount() { return costAmount; }
    public void setCostAmount(BigDecimal costAmount) { this.costAmount = costAmount; }
    public String getCostCurrency() { return costCurrency; }
    public void setCostCurrency(String costCurrency) { this.costCurrency = costCurrency; }
    public BigDecimal getCostExchangeRate() { return costExchangeRate; }
    public void setCostExchangeRate(BigDecimal costExchangeRate) { this.costExchangeRate = costExchangeRate; }
    public String getLink() { return link; }
    public void setLink(String link) { this.link = link; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
