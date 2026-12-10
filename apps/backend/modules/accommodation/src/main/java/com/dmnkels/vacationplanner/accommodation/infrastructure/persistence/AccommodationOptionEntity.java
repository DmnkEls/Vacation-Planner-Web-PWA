package com.dmnkels.vacationplanner.accommodation.infrastructure.persistence;

import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

@Entity
@Table(name = "accommodation_options", schema = "accommodation")
public class AccommodationOptionEntity {

    @Id
    private UUID id;
    private UUID tripId;
    private String name;
    private String placeName;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String link;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private PriceUnit priceUnit;
    private Integer nights;
    private String currency;
    private BigDecimal exchangeRate;
    private LocalDate freeCancellationUntil;
    private String cancellationTerms;
    @Enumerated(EnumType.STRING)
    private Board board;
    private String notes;
    private int position;
    private LocalDate checkInDate;
    private LocalTime checkInTime;
    private LocalDate checkOutDate;
    private LocalTime checkOutTime;
    private String address;
    private String bookingReference;
    private String contactName;
    private String contactPhone;
    private String contactEmail;
    @Enumerated(EnumType.STRING)
    private OptionStatus status;
    private Instant createdAt;

    /** Hafenplan einer Kreuzfahrt als eigene Tabelle; leer bei gewöhnlichen Unterkünften. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "port_calls", schema = "accommodation",
            joinColumns = @JoinColumn(name = "option_id"))
    @OrderBy("callDate ASC")
    @Fetch(FetchMode.SUBSELECT)
    private List<PortCallEmbeddable> portCalls = new ArrayList<>();

    public AccommodationOptionEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPlaceName() { return placeName; }
    public void setPlaceName(String placeName) { this.placeName = placeName; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public String getLink() { return link; }
    public void setLink(String link) { this.link = link; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public PriceUnit getPriceUnit() { return priceUnit; }
    public void setPriceUnit(PriceUnit priceUnit) { this.priceUnit = priceUnit; }
    public Integer getNights() { return nights; }
    public void setNights(Integer nights) { this.nights = nights; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public void setExchangeRate(BigDecimal exchangeRate) { this.exchangeRate = exchangeRate; }
    public LocalDate getFreeCancellationUntil() { return freeCancellationUntil; }
    public void setFreeCancellationUntil(LocalDate freeCancellationUntil) { this.freeCancellationUntil = freeCancellationUntil; }
    public String getCancellationTerms() { return cancellationTerms; }
    public void setCancellationTerms(String cancellationTerms) { this.cancellationTerms = cancellationTerms; }
    public Board getBoard() { return board; }
    public void setBoard(Board board) { this.board = board; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
    public LocalDate getCheckInDate() { return checkInDate; }
    public void setCheckInDate(LocalDate checkInDate) { this.checkInDate = checkInDate; }
    public LocalTime getCheckInTime() { return checkInTime; }
    public void setCheckInTime(LocalTime checkInTime) { this.checkInTime = checkInTime; }
    public LocalDate getCheckOutDate() { return checkOutDate; }
    public void setCheckOutDate(LocalDate checkOutDate) { this.checkOutDate = checkOutDate; }
    public LocalTime getCheckOutTime() { return checkOutTime; }
    public void setCheckOutTime(LocalTime checkOutTime) { this.checkOutTime = checkOutTime; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }
    public String getContactName() { return contactName; }
    public void setContactName(String contactName) { this.contactName = contactName; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public OptionStatus getStatus() { return status; }
    public void setStatus(OptionStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<PortCallEmbeddable> getPortCalls() { return portCalls; }
}
