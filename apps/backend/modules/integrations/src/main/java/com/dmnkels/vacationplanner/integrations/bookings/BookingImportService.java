package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.common.domain.BookingImports;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import com.dmnkels.vacationplanner.integrations.exchange.ExchangeRateService;
import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.weather.OpenMeteoClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Buchung importieren (#114): Bestätigung annehmen, gleich im Hintergrund auslesen, Flüge, Bahn- und Fährfahrten,
 * Unterkunft, Tickets und Mietwagen in der passenden Reise anlegen, „zu prüfen“ markieren und den Nutzer per Push
 * benachrichtigen.
 */
@Service
public class BookingImportService {

    private static final Logger log = LoggerFactory.getLogger(BookingImportService.class);
    static final int MAX_BYTES = 10 * 1024 * 1024;
    static final Set<String> TYPES = Set.of("application/pdf", "text/plain", "text/html", "message/rfc822", "image/png",
            "image/jpeg", "image/webp", "image/gif", "image/bmp", "image/tiff");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.");

    /** Angelegter Eintrag: {@code kind} ROUTE, STAY oder ACTIVITY. */
    public record BookingItem(String kind, UUID id, String summary) {
    }

    public record BookingImportView(UUID id, String status, UUID tripId, String fileName, String source, String message,
                             List<BookingItem> items, Instant createdAt, Instant finishedAt, List<ConfirmItem> toConfirm,
                             boolean retryable) {
    }

    /** Ein Flug oder eine Fahrt aus dem Entwurf, deren Zeiten zu bestätigen sind – so gelesen, wie sie im Text standen. */
    public record ConfirmItem(String kind, int index, String label, LocalDate departureDate, LocalTime departureTime,
                              LocalDate arrivalDate, LocalTime arrivalTime) {
    }

    /** Korrektur eines Eintrags; was nicht geändert wurde, bleibt wie gelesen. */
    public record ConfirmPart(String kind, int index, LocalDate departureDate, LocalTime departureTime,
                              LocalDate arrivalDate, LocalTime arrivalTime) {
    }

    public record ConfirmRequest(List<ConfirmPart> parts) {
    }

    public record BookingReviewView(String kind, UUID itemId, UUID importId, String source, String summary, Instant createdAt) {
    }

    private final BookingImportRepository repository;
    private final BookingText texts;
    private final BookingReader reader;
    private final ObjectProvider<BookingImports.Routes> routes;
    private final ObjectProvider<BookingImports.Stays> stays;
    private final ObjectProvider<BookingImports.Activities> activities;
    private final TripAccess access;
    private final TripFacts trips;
    private final ExchangeRateService rates;
    private final OpenMeteoClient weather;
    private final EventBus events;
    private final PlaceLookup places;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();
    /** Startet die Auswertung gleich nach dem Hochladen (#190), statt auf den nächsten Durchlauf zu warten. */
    private final ExecutorService kick = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("booking-import").factory());
    private final boolean processOnSubmit;
    /** Höchstzahl der Durchläufe je Anstoß – schützt vor einer Schleife, falls ein Import QUEUED bleibt. */
    private static final int MAX_ROUNDS = 20;

    public BookingImportService(BookingImportRepository repository, BookingText texts, BookingReader reader,
                                ObjectProvider<BookingImports.Routes> routes, ObjectProvider<BookingImports.Stays> stays,
                                ObjectProvider<BookingImports.Activities> activities, TripAccess access, TripFacts trips,
                                ExchangeRateService rates, OpenMeteoClient weather,
                                EventBus events, PlaceLookup places, TransactionTemplate tx, ObjectMapper json, Clock clock,
                                @Value("${app.bookings.process-on-submit:true}") boolean processOnSubmit) {
        this.processOnSubmit = processOnSubmit;
        this.repository = repository;
        this.texts = texts;
        this.reader = reader;
        this.routes = routes;
        this.stays = stays;
        this.activities = activities;
        this.access = access;
        this.trips = trips;
        this.rates = rates;
        this.weather = weather;
        this.events = events;
        this.places = places;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    /** Annehmen und vormerken; die Auswertung läuft gleich im Hintergrund. */
    public BookingImportView submit(UUID userId, UUID tripId, String fileName, String mediaType, byte[] content, String text) {
        if (tripId != null) {
            access.requireEdit(tripId, userId);
        }
        boolean hasFile = content != null && content.length > 0;
        boolean hasText = text != null && !text.isBlank();
        if (!hasFile && !hasText) {
            throw new IllegalArgumentException("Datei oder Text der Bestätigung fehlt.");
        }
        if (hasFile && content.length > MAX_BYTES) {
            throw new IllegalArgumentException("Die Datei ist größer als 10 MB.");
        }
        String type = mediaType == null ? null : mediaType.toLowerCase(Locale.ROOT).split(";")[0].trim();
        if (hasFile && type != null && !type.isEmpty() && !type.equals("application/octet-stream") && !TYPES.contains(type)) {
            throw new IllegalArgumentException("Dieses Dateiformat kann ich nicht lesen – PDF, Bild oder Text geht.");
        }
        UUID id = UUID.randomUUID();
        String name = fileName == null ? null : fileName.replaceAll("[\\p{Cntrl}/\\\\]", "_");
        repository.insert(id, userId, tripId, name == null ? null : name.substring(0, Math.min(200, name.length())),
                type, hasFile ? content : null, hasText ? text.substring(0, Math.min(100_000, text.length())) : null,
                clock.instant());
        BookingImportView view = view(repository.find(id).orElseThrow());
        startNow();
        return view;
    }

    /**
     * Einen gescheiterten Import erneut auswerten (#190): Der gelesene Text ist gespeichert, die Datei muss nicht noch
     * einmal hochgeladen werden.
     */
    public BookingImportView retry(UUID userId, UUID importId) {
        BookingImportRepository.Job job = repository.find(importId).filter(j -> j.userId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Import nicht gefunden: " + importId));
        if (!isRetryable(job)) {
            throw new IllegalStateException("Dieser Import lässt sich nicht noch einmal auswerten – bitte die Datei neu hochladen.");
        }
        if (job.tripId() != null) {
            access.requireEdit(job.tripId(), userId);
        }
        if (repository.requeue(importId) == 0) {
            throw new IllegalStateException("Dieser Import lässt sich nicht noch einmal auswerten – bitte die Datei neu hochladen.");
        }
        BookingImportView view = view(repository.find(importId).orElseThrow());
        startNow();
        return view;
    }

    private static boolean isRetryable(BookingImportRepository.Job job) {
        return "FAILED".equals(job.status()) && job.text() != null && !job.text().isBlank();
    }

    private void startNow() {
        if (!processOnSubmit) {
            return;
        }
        try {
            kick.execute(this::work);
        } catch (RejectedExecutionException e) {
            log.debug("[bookings] Sofortige Auswertung nicht gestartet, der nächste Durchlauf übernimmt: {}", e.toString());
        }
    }

    public List<BookingImportView> recent(UUID userId) {
        return repository.recentOf(userId, 20).stream().map(this::view).toList();
    }

    /** Einen Import ohne passende Reise einer Reise zuordnen. */
    public BookingImportView assign(UUID userId, UUID importId, UUID tripId) {
        access.requireEdit(tripId, userId);
        BookingImportRepository.Job job = repository.find(importId).filter(j -> j.userId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Import nicht gefunden: " + importId));
        if (!"NEEDS_TRIP".equals(job.status()) || job.draft() == null) {
            throw new IllegalStateException("Dieser Import braucht keine Reise mehr.");
        }
        BookingDraft draft = json.readValue(job.draft(), BookingDraft.class);
        create(job, tripId, draft, job.text(), job.source(), false);
        return view(repository.find(importId).orElseThrow());
    }

    /** Gelesene Zeiten bestätigen oder korrigiert übernehmen; die Prüfung läuft danach wie bei einem neuen Import. */
    public BookingImportView confirmImport(UUID userId, UUID importId, List<ConfirmPart> parts) {
        BookingImportRepository.Job job = repository.find(importId).filter(j -> j.userId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Import nicht gefunden: " + importId));
        if (!"NEEDS_CONFIRMATION".equals(job.status()) || job.draft() == null || job.tripId() == null) {
            throw new IllegalStateException("Bei diesem Import gibt es nichts mehr zu bestätigen.");
        }
        access.requireEdit(job.tripId(), userId);
        BookingDraft draft = applyCorrections(json.readValue(job.draft(), BookingDraft.class), parts == null ? List.of() : parts);
        create(job, job.tripId(), draft, job.text(), job.source(), true);
        return view(repository.find(importId).orElseThrow());
    }

    /** Korrekturen auf den gelesenen Entwurf anwenden; Flüge und Fahrten werden über ihre Reihenfolge angesprochen. */
    static BookingDraft applyCorrections(BookingDraft draft, List<ConfirmPart> parts) {
        List<BookingDraft.Flight> flights = new ArrayList<>(draft.flights());
        List<BookingDraft.Journey> journeys = draft.journeys() == null ? new ArrayList<>() : new ArrayList<>(draft.journeys());
        for (ConfirmPart p : parts) {
            if (p.departureDate() == null || p.departureTime() == null || p.arrivalTime() == null) {
                throw new IllegalArgumentException("Abflugdatum, Abflugzeit und Ankunftszeit fehlen.");
            }
            if ("FLIGHT".equals(p.kind()) && p.index() >= 0 && p.index() < flights.size()) {
                BookingDraft.Flight f = flights.get(p.index());
                flights.set(p.index(), new BookingDraft.Flight(f.number(), f.from(), f.to(),
                        p.departureDate(), p.departureTime(), p.arrivalDate(), p.arrivalTime()));
            } else if ("JOURNEY".equals(p.kind()) && p.index() >= 0 && p.index() < journeys.size()) {
                BookingDraft.Journey j = journeys.get(p.index());
                journeys.set(p.index(), new BookingDraft.Journey(j.mode(), j.number(), j.from(), j.to(),
                        p.departureDate(), p.departureTime(), p.arrivalDate(), p.arrivalTime()));
            } else {
                throw new IllegalArgumentException("Diesen Eintrag gibt es in der Buchung nicht.");
            }
        }
        return new BookingDraft(flights, draft.stay(), draft.totalAmount(), draft.totalCurrency(), draft.reference(),
                journeys, draft.tickets(), draft.car());
    }

    public List<BookingReviewView> reviews(UUID userId, UUID tripId) {
        access.requireView(tripId, userId);
        return repository.reviewsOf(tripId).stream()
                .map(r -> new BookingReviewView(r.kind(), r.itemId(), r.importId(), r.source(), r.summary(), r.createdAt())).toList();
    }

    public void confirm(UUID userId, UUID tripId, String kind, UUID itemId) {
        access.requireEdit(tripId, userId);
        if (!repository.removeReview(tripId, kind, itemId)) {
            throw new NotFoundException("Kein Eintrag zu prüfen: " + itemId);
        }
    }

    @Scheduled(fixedDelayString = "${app.bookings.poll:PT15S}", initialDelayString = "PT30S")
    public void work() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            // Während diese Schleife läuft, gibt es keine andere Auswertung: Was „in Arbeit“ steht, wurde unterbrochen.
            repository.requeueInProgress();
            // Bis die Warteschlange leer ist, damit mehrere Uploads nicht je 15 Sekunden aufeinander warten
            for (int round = 0; round < MAX_ROUNDS; round++) {
                List<BookingImportRepository.Job> batch = repository.queued(5);
                if (batch.isEmpty()) {
                    break;
                }
                for (BookingImportRepository.Job job : batch) {
                    try {
                        long started = System.nanoTime();
                        process(job);
                        log.info("[bookings] Import {} ausgewertet in {} s", job.id(), (System.nanoTime() - started) / 1_000_000_000L);
                    } catch (RuntimeException e) {
                        log.warn("[bookings] Import {} abgebrochen: {}", job.id(), e.toString());
                        fail(job, null, null, "Die Auswertung ist abgebrochen. Bitte später noch einmal hochladen.");
                    }
                }
            }
        } finally {
            running.set(false);
        }
    }

    /** Offene Importe einer gelöschten Reise beenden (#191). */
    public void cancelForTrip(UUID tripId) {
        int n = repository.cancelQueuedForTrip(tripId, clock.instant());
        if (n > 0) {
            log.info("[bookings] {} wartende Importe der gelöschten Reise beendet", n);
        }
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "${app.menus.zone:Europe/Berlin}")
    public void cleanup() {
        int gone = repository.deleteOlderThan(clock.instant().minus(Duration.ofDays(180)));
        if (gone > 0) {
            log.info("[bookings] {} alte Importe gelöscht", gone);
        }
    }

    /** Nur die Tickets, die die Regeln in den Zeilen finden; leer, wenn keine gefunden werden. */
    static Optional<BookingDraft> ticketsOnly(String text, LocalDate today) {
        List<BookingDraft.Ticket> tickets = TicketRules.of(text, today);
        return tickets.isEmpty() ? Optional.empty()
                : Optional.of(new BookingDraft(List.of(), null, null, null, null, List.of(), tickets, null));
    }

    void process(BookingImportRepository.Job job) {
        repository.markInProgress(job.id());
        BookingText.Extracted text;
        try {
            byte[] content = repository.content(job.id()).orElse(null);
            text = texts.extract(job.sharedText(), job.mediaType(), job.fileName(), content);
        } catch (BookingText.UnreadableException e) {
            fail(job, null, null, e.getMessage() + " Bitte von Hand eintragen.");
            return;
        } catch (RuntimeException e) {
            log.warn("[bookings] Import {} nicht lesbar: {}", job.id(), e.toString());
            fail(job, null, null, "Die Datei ließ sich nicht lesen. Bitte von Hand eintragen.");
            return;
        }
        LocalDate today = LocalDate.now(clock);
        BookingImports.Routes routePort = routes.getIfAvailable();
        BookingFacts facts = BookingFacts.of(text.text(), today,
                code -> routePort != null && routePort.airport(code).isPresent());
        Optional<BookingDraft> draft;
        try {
            draft = reader.read(text.text(), facts);
        } catch (LlmUnavailableException e) {
            // Ohne Sprachmodell zählen nur die Regeln: Tickets aus Tour- und Ticketzeilen mit Datum
            log.warn("[bookings] Import {}: {} – es zählen nur Regeln", job.id(), e.getMessage());
            draft = ticketsOnly(text.text(), today);
            if (draft.isEmpty()) {
                fail(job, text.text(), text.source(),
                        "Das Sprachmodell hat nicht rechtzeitig geantwortet. Bitte von Hand eintragen oder später noch einmal hochladen.");
                return;
            }
        } catch (RuntimeException e) {
            log.warn("[bookings] Import {}: Zuordnung fehlgeschlagen: {}", job.id(), e.toString());
            draft = Optional.empty();
        }
        if (draft.isEmpty() || draft.get().isEmpty()) {
            draft = ticketsOnly(text.text(), today);
        }
        if (draft.isEmpty() || draft.get().isEmpty()) {
            fail(job, text.text(), text.source(),
                    "Keine Buchung erkannt (Flug, Bahn, Fähre, Unterkunft, Ticket, Mietwagen). Bitte von Hand eintragen.");
            return;
        }
        BookingDraft settled = draft.get().settledFlights();
        log.info("[bookings] Import {}: {} Flüge, {} Fahrten, {} Tickets, Unterkunft {}", job.id(), settled.flights().size(),
                settled.journeys().size(), settled.tickets().size(), settled.stay() != null ? "ja" : "nein");
        UUID tripId = job.tripId() != null ? job.tripId() : matchTrip(job.userId(), settled).orElse(null);
        if (tripId == null) {
            String draftJson = json.writeValueAsString(settled);
            String question = headline(settled) + " – zu welcher Reise gehört das?";
            tx.executeWithoutResult(s -> {
                repository.finish(job.id(), null, "NEEDS_TRIP", text.text(), text.source(), draftJson, null,
                        "Zu welcher Reise gehört das?", clock.instant());
                notify(job, null, "NEEDS_TRIP", "Buchung ohne Reise", question, "/import");
            });
            return;
        }
        create(job, tripId, settled, text.text(), text.source(), false);
    }

    /** Einträge anlegen, „zu prüfen“ markieren, Push – alles in einer Transaktion. */
    /**
     * @param confirmed true, wenn der Nutzer die gelesenen oder korrigierten Zeiten bestätigt hat. Dann kommt der Import
     *                  nicht erneut in die Rückfrage; Einträge mit weiterhin unpassenden Zeiten werden als Hinweis vermerkt.
     */
    private void create(BookingImportRepository.Job job, UUID tripId, BookingDraft draft, String text, String source, boolean confirmed) {
        TripFact fact = trips.factOfOrDefault(tripId);
        List<BookingItem> items = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        BookingImports.Routes routePort = routes.getIfAvailable();
        BookingImports.Stays stayPort = stays.getIfAvailable();
        String note = "SCAN".equals(source) ? "Aus Scan gelesen – Zahlen besonders prüfen." : "Aus Bestätigung übernommen.";
        Money total = money(draft.totalAmount(), draft.totalCurrency(), fact.currency(), notes);
        boolean totalUsed = false;
        List<Runnable> work = new ArrayList<>();
        if (draft.stay() != null && stayPort != null) {
            BookingDraft.Stay st = draft.stay();
            if (draft.reference() != null && stayPort.hasBookingReference(tripId, draft.reference())) {
                notes.add("Unterkunft war schon eingetragen.");
            } else {
                // Ort und Koordinaten aus der Adresse (wie die Ortssuche im Formular); ohne Treffer der Ort aus der Adresse
                Optional<PlaceLookup.Place> place = places.find(st.address());
                String placeName = place.map(PlaceLookup.Place::name).orElseGet(() -> StayHints.town(st.address()));
                String board = StayHints.board(text);
                if (StayHints.isCruise(text)) {
                    notes.add("Kreuzfahrt – den Hafenplan bitte von Hand ergänzen.");
                }
                work.add(() -> {
                    BookingImports.AddedStay added = stayPort.add(tripId, new BookingImports.ImportedStay(st.name(), st.address(),
                            placeName, place.map(PlaceLookup.Place::latitude).orElse(null),
                            place.map(PlaceLookup.Place::longitude).orElse(null),
                            st.checkInDate(), st.checkInTime(), st.checkOutDate(), st.checkOutTime(), draft.reference(),
                            total == null ? null : total.amount(), total == null ? null : total.currency(),
                            total == null ? null : total.rate(), st.phone(), st.email(), board, note));
                    items.add(new BookingItem("STAY", added.id(), st.name() + ", " + st.checkInDate().format(DAY) + "–" + st.checkOutDate().format(DAY)));
                    if (added.notBookedReason() != null) {
                        notes.add("Unterkunft „" + st.name() + "“ steht im Blick, nicht als gebucht: " + added.notBookedReason());
                    }
                });
                totalUsed = true;
            }
        }
        boolean flightCost = false;
        List<String> unclearTimes = new ArrayList<>();
        if (routePort != null) {
            boolean first = !totalUsed;
            for (BookingDraft.Flight f : draft.flights()) {
                Optional<OffsetDateTime[]> times = flightTimes(routePort, f);
                if (times.isEmpty()) {
                    notes.add("Flug " + f.from() + " → " + f.to() + ": Zeiten passen nicht zusammen – gelesen: "
                            + readTimes(f.departureDate(), f.departureTime(), f.arrivalDate(), f.arrivalTime()) + ". Bitte prüfen.");
                    unclearTimes.add("Flug " + f.from() + " → " + f.to());
                    continue;
                }
                if (f.number() != null && routePort.has(tripId, f.number(), times.get()[0].toLocalDate())) {
                    notes.add("Flug " + f.number() + " war schon eingetragen.");
                    continue;
                }
                Money cost = first ? total : null;
                flightCost |= first;
                String routeNote = note + (first && total != null && draft.flights().size() > 1 ? " Preis gilt für alle Flüge der Buchung." : "")
                        + nextDayHint(f.arrivalDate(), f.departureDate(), times.get()[1]);
                first = false;
                work.add(() -> {
                    UUID id = routePort.add(tripId, new BookingImports.ImportedRoute("FLIGHT", f.from(), null, f.to(), null,
                            times.get()[0], times.get()[1], f.number(), draft.reference(),
                            cost == null ? null : cost.amount(), cost == null ? null : cost.currency(),
                            cost == null ? null : cost.rate(), routeNote));
                    items.add(new BookingItem("ROUTE", id, "Flug " + (f.number() == null ? "" : f.number() + " ") + f.from() + " → " + f.to()
                            + " am " + f.departureDate().format(DAY)));
                });
            }
        }
        BookingImports.Activities activityPort = activities.getIfAvailable();
        boolean costPlaced = totalUsed || flightCost;
        if (routePort != null && !draft.journeys().isEmpty()) {
            if (draft.reference() != null && routePort.hasBookingReference(tripId, draft.reference())) {
                notes.add("Fahrt war schon eingetragen.");
            } else {
                ZoneId zone = tripZone(tripId, routePort, draft);
                for (BookingDraft.Journey j : draft.journeys()) {
                    Optional<OffsetDateTime[]> times = journeyTimes(j, zone);
                    String label = journeyLabel(j.mode()) + (j.number() == null ? "" : " " + j.number());
                    if (times.isEmpty()) {
                        notes.add(label + " " + j.from() + " → " + j.to() + ": Zeiten passen nicht zusammen – gelesen: "
                                + readTimes(j.departureDate(), j.departureTime(), j.arrivalDate(), j.arrivalTime()) + ". Bitte prüfen.");
                        unclearTimes.add(label + " " + j.from() + " → " + j.to());
                        continue;
                    }
                    if (j.number() != null && routePort.has(tripId, j.number(), times.get()[0].toLocalDate())) {
                        notes.add(label + " war schon eingetragen.");
                        continue;
                    }
                    Money cost = costPlaced ? null : total;
                    String journeyNote = note + (!costPlaced && total != null && draft.journeys().size() > 1
                            ? " Preis gilt für alle Fahrten der Buchung." : "")
                            + nextDayHint(j.arrivalDate(), j.departureDate(), times.get()[1]);
                    costPlaced = true;
                    work.add(() -> {
                        UUID id = routePort.add(tripId, new BookingImports.ImportedRoute(routeMode(j.mode()), null, j.from(), null,
                                j.to(), times.get()[0], times.get()[1], j.number(), draft.reference(),
                                cost == null ? null : cost.amount(), cost == null ? null : cost.currency(),
                                cost == null ? null : cost.rate(), journeyNote));
                        items.add(new BookingItem("ROUTE", id, label + " " + j.from() + " → " + j.to() + " am "
                                + j.departureDate().format(DAY)));
                    });
                }
            }
        }
        if (routePort != null && draft.car() != null) {
            BookingDraft.RentalCar car = draft.car();
            if (draft.reference() != null && routePort.hasBookingReference(tripId, draft.reference())) {
                notes.add("Mietwagen war schon eingetragen.");
            } else {
                ZoneId zone = tripZone(tripId, routePort, draft);
                OffsetDateTime pickup = car.pickupDate().atTime(car.pickupTime() == null ? LocalTime.of(10, 0) : car.pickupTime())
                        .atZone(zone).toOffsetDateTime();
                OffsetDateTime back = car.returnDate().atTime(car.returnTime() == null ? LocalTime.of(10, 0) : car.returnTime())
                        .atZone(zone).toOffsetDateTime();
                if (!back.isAfter(pickup)) {
                    notes.add("Mietwagen: Rückgabe liegt nicht nach der Abholung.");
                } else {
                    Money cost = costPlaced ? null : total;
                    costPlaced = true;
                    String from = car.pickupPlace() != null ? car.pickupPlace() : car.company();
                    String to = car.returnPlace() != null ? car.returnPlace() : from;
                    String carNote = note + " Mietwagen" + (car.company() == null ? "" : " bei " + car.company()) + "."
                            + (car.pickupTime() == null || car.returnTime() == null ? " Uhrzeit fehlte – 10:00 angenommen." : "");
                    Optional<PlaceLookup.Place> fromPlace = car.pickupPlace() == null ? Optional.empty() : places.find(car.pickupPlace());
                    Optional<PlaceLookup.Place> toPlace = car.returnPlace() == null ? Optional.empty() : places.find(car.returnPlace());
                    if (car.pickupPlace() != null && fromPlace.isEmpty()) notes.add("Mietwagen: Abholort nicht auf der Karte gefunden.");
                    if (car.returnPlace() != null && toPlace.isEmpty()) notes.add("Mietwagen: Rückgabeort nicht auf der Karte gefunden.");
                    work.add(() -> {
                        UUID id = routePort.addWithCoordinates(tripId, new BookingImports.ImportedRoute("CAR", null, from, null, to, pickup, back,
                                null, draft.reference(), cost == null ? null : cost.amount(),
                                cost == null ? null : cost.currency(), cost == null ? null : cost.rate(), carNote,
                                fromPlace.map(PlaceLookup.Place::latitude).orElse(null), fromPlace.map(PlaceLookup.Place::longitude).orElse(null),
                                toPlace.map(PlaceLookup.Place::latitude).orElse(null), toPlace.map(PlaceLookup.Place::longitude).orElse(null)));
                        items.add(new BookingItem("ROUTE", id, "Mietwagen" + (car.company() == null ? "" : " " + car.company())
                                + ", " + car.pickupDate().format(DAY) + "–" + car.returnDate().format(DAY)));
                    });
                }
            }
        }
        if (activityPort != null) {
            for (BookingDraft.Ticket t : draft.tickets()) {
                if (activityPort.has(tripId, t.title(), t.date())) {
                    notes.add("Ticket „" + t.title() + "“ war schon eingetragen.");
                    continue;
                }
                Money cost = costPlaced ? null : total;
                String ticketNote = note + (!costPlaced && total != null && draft.tickets().size() > 1
                        ? " Preis gilt für alle Tickets der Buchung." : "");
                costPlaced = true;
                work.add(() -> {
                    UUID id = activityPort.add(tripId, new BookingImports.ImportedActivity(t.title(), t.place(), t.date(), t.time(),
                            draft.reference(), cost == null ? null : cost.amount(), cost == null ? null : cost.currency(),
                            cost == null ? null : cost.rate(), ticketNote));
                    items.add(new BookingItem("ACTIVITY", id, t.title() + " am " + t.date().format(DAY)));
                });
            }
        }
        if (confirmed && !unclearTimes.isEmpty()) {
            notes.add("Diese Zeiten lassen sich nicht eintragen, bitte von Hand ergänzen: " + String.join("; ", unclearTimes) + ".");
        }
        if (!unclearTimes.isEmpty() && !confirmed) {
            // Nichts wird angelegt, bis der Nutzer die Zeiten bestätigt oder korrigiert hat.
            String draftJson = json.writeValueAsString(draft);
            String question = "Stimmen die Zeiten? " + String.join("; ", unclearTimes);
            String reviewMessage = String.join(" ", notes);
            tx.executeWithoutResult(s -> {
                repository.finish(job.id(), tripId, "NEEDS_CONFIRMATION", text, source, draftJson, null, reviewMessage, clock.instant());
                notify(job, tripId, "NEEDS_CONFIRMATION", "Zeiten prüfen", question, "/import");
            });
            return;
        }
        // Jeder Eintrag in einer eigenen Transaktion: Ein Fehler bei einem Eintrag rollt nicht den ganzen Import zurück
        // und markiert die gemeinsame Transaktion nicht als „nur Rollback“.
        for (Runnable w : work) {
            try {
                tx.executeWithoutResult(s -> w.run());
            } catch (RuntimeException e) {
                log.warn("[bookings] Import {}: Eintrag nicht angelegt: {}", job.id(), e.toString());
                notes.add("Ein Eintrag ließ sich nicht anlegen" + (e.getMessage() == null ? "." : ": " + e.getMessage()));
            }
        }
        try {
            tx.executeWithoutResult(s -> {
                Instant now = clock.instant();
                for (BookingItem item : items) {
                    repository.addReview(new BookingImportRepository.Review(item.kind(), item.id(), tripId, job.id(),
                            source == null ? "TEXT" : source, item.summary(), now));
                }
                String message = notes.isEmpty() ? null : String.join(" ", notes);
                String draftJson = json.writeValueAsString(draft);
                if (items.isEmpty()) {
                    repository.finish(job.id(), tripId, "FAILED", text, source, draftJson, "[]",
                            message == null ? "Nichts Neues zum Eintragen." : message, now);
                    notify(job, tripId, "FAILED", "Buchung nicht eingetragen", message == null ? "Nichts Neues zum Eintragen." : message,
                            "/import");
                    return;
                }
                repository.finish(job.id(), tripId, "DONE", text, source, draftJson, json.writeValueAsString(items), message, now);
                String body = items.size() == 1 ? items.get(0).summary() + " eingetragen – bitte prüfen."
                        : items.size() + " Einträge eingetragen (" + items.get(0).summary() + " …) – bitte prüfen.";
                notify(job, tripId, "DONE", "Buchung eingetragen", body, "/trips/" + tripId);
            });
        } catch (RuntimeException e) {
            log.warn("[bookings] Import {}: Anlegen fehlgeschlagen: {}", job.id(), e.toString());
            String reason = e instanceof IllegalArgumentException || e instanceof IllegalStateException ? e.getMessage()
                    : "Die Einträge ließen sich nicht anlegen.";
            // Entwurf behalten (#190): Text und Gelesenes bleiben, „Nochmal versuchen“ braucht kein neues Hochladen
            fail(job, text, source, json.writeValueAsString(draft), reason + " Bitte von Hand eintragen.");
        }
    }

    private record Money(BigDecimal amount, String currency, BigDecimal rate) {
    }

    /** Betrag mit Kurs zur Reisewährung; ohne Kurs lieber ohne Betrag als mit falschem. */
    private Money money(BigDecimal amount, String currency, String tripCurrency, List<String> notes) {
        if (amount == null || currency == null || amount.signum() <= 0) {
            return null;
        }
        if (currency.equals(tripCurrency)) {
            return new Money(amount, currency, null);
        }
        try {
            return new Money(amount, currency, rates.rate(currency, tripCurrency).rate());
        } catch (RuntimeException e) {
            notes.add("Preis " + amount.toPlainString() + " " + currency + " ohne Kurs nicht übernommen.");
            return null;
        }
    }

    /** Ortszeiten an den Flughäfen; Ankunft ohne Datum am selben Tag, über Mitternacht am nächsten. */
    Optional<OffsetDateTime[]> flightTimes(BookingImports.Routes port, BookingDraft.Flight f) {
        ZoneId fromZone = zone(port, f.from());
        ZoneId toZone = zone(port, f.to());
        OffsetDateTime departure = f.departureDate().atTime(f.departureTime()).atZone(fromZone).toOffsetDateTime();
        LocalDate arrivalDay = f.arrivalDate() != null ? f.arrivalDate() : f.departureDate();
        OffsetDateTime arrival = arrivalDay.atTime(f.arrivalTime()).atZone(toZone).toOffsetDateTime();
        if (f.arrivalDate() == null && arrival.isBefore(departure)) {
            arrival = arrivalDay.plusDays(1).atTime(f.arrivalTime()).atZone(toZone).toOffsetDateTime();
        }
        if (arrival.isBefore(departure) || Duration.between(departure, arrival).toHours() > 30) {
            return Optional.empty();
        }
        return Optional.of(new OffsetDateTime[]{departure, arrival});
    }

    /** Hinweis für die Notiz am Eintrag, wenn das Ankunftsdatum fehlte und der Folgetag angenommen wurde; sonst leer. */
    static String nextDayHint(LocalDate readArrivalDay, LocalDate departureDay, OffsetDateTime arrival) {
        return readArrivalDay == null && arrival.toLocalDate().isAfter(departureDay)
                ? " Ankunftsdatum fehlte – Ankunft am Folgetag angenommen." : "";
    }

    /** Die Zeiten so, wie sie im Text standen – für den Hinweis, wenn sie nicht zusammenpassen. */
    static String readTimes(LocalDate departureDay, LocalTime departureTime, LocalDate arrivalDay, LocalTime arrivalTime) {
        String departure = (departureDay == null ? "(ohne Datum)" : departureDay.format(DAY)) + " " + departureTime;
        String arrival = (arrivalDay == null ? "(ohne Datum)" : arrivalDay.format(DAY)) + " " + arrivalTime;
        return "Abflug " + departure + ", Ankunft " + arrival;
    }

    /** Ortszeiten einer Fahrt; Ankunft ohne Datum am selben Tag, über Mitternacht am nächsten. */
    static Optional<OffsetDateTime[]> journeyTimes(BookingDraft.Journey j, ZoneId zone) {
        OffsetDateTime departure = j.departureDate().atTime(j.departureTime()).atZone(zone).toOffsetDateTime();
        LocalDate arrivalDay = j.arrivalDate() != null ? j.arrivalDate() : j.departureDate();
        OffsetDateTime arrival = arrivalDay.atTime(j.arrivalTime()).atZone(zone).toOffsetDateTime();
        if (j.arrivalDate() == null && arrival.isBefore(departure)) {
            arrival = arrivalDay.plusDays(1).atTime(j.arrivalTime()).atZone(zone).toOffsetDateTime();
        }
        if (arrival.isBefore(departure) || Duration.between(departure, arrival).toHours() > 48) {
            return Optional.empty();
        }
        return Optional.of(new OffsetDateTime[]{departure, arrival});
    }

    /**
     * Zeitzone für Bahn, Fähre und Mietwagen: Bahnhöfe haben kein Verzeichnis. Ein Flughafen derselben Buchung
     * (Rail&amp;Fly), sonst das Ziel der Reise, sonst Europe/Berlin.
     */
    private ZoneId tripZone(UUID tripId, BookingImports.Routes port, BookingDraft draft) {
        if (!draft.flights().isEmpty()) {
            return zone(port, draft.flights().get(0).to());
        }
        return trips.destinationOf(tripId)
                .flatMap(d -> weather.timezone(d.latitude(), d.longitude()))
                .flatMap(BookingImportService::zoneOf)
                .orElse(ZoneId.of("Europe/Berlin"));
    }

    private static Optional<ZoneId> zoneOf(String id) {
        try {
            return Optional.of(ZoneId.of(id));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static String routeMode(String journeyMode) {
        return switch (journeyMode) {
            case "TRAIN" -> "TRAIN";
            case "FERRY" -> "FERRY";
            default -> "OTHER";
        };
    }

    static String journeyLabel(String journeyMode) {
        return switch (journeyMode) {
            case "TRAIN" -> "Zug";
            case "FERRY" -> "Fähre";
            default -> "Bus";
        };
    }

    private ZoneId zone(BookingImports.Routes port, String iata) {
        return port.airport(iata)
                .filter(a -> a.latitude() != null && a.longitude() != null)
                .flatMap(a -> weather.timezone(a.latitude().doubleValue(), a.longitude().doubleValue()))
                .map(z -> {
                    try {
                        return ZoneId.of(z);
                    } catch (RuntimeException e) {
                        return null;
                    }
                })
                .orElse(ZoneId.of("Europe/Berlin"));
    }

    /** Die eine Reise des Nutzers, in deren Zeitraum (± 1 Tag) die Buchung liegt; sonst keine. */
    Optional<UUID> matchTrip(UUID userId, BookingDraft draft) {
        LocalDate first = draft.firstDay();
        LocalDate last = draft.lastDay();
        if (first == null) {
            return Optional.empty();
        }
        List<UUID> candidates = new ArrayList<>();
        for (UUID tripId : access.tripIdsOf(userId)) {
            if (!access.roleOf(tripId, userId).map(TripRole::canEdit).orElse(false)) {
                continue;
            }
            TripFact fact = trips.factOf(tripId).orElse(null);
            if (fact == null || !fact.hasPeriod()) {
                continue;
            }
            LocalDate start = fact.startDate().minusDays(1);
            LocalDate end = fact.endDate().plusDays(1);
            if (!first.isBefore(start) && !first.isAfter(end) && (last == null || !last.isAfter(end.plusDays(1)))) {
                candidates.add(tripId);
            }
        }
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    private void fail(BookingImportRepository.Job job, String text, String source, String message) {
        fail(job, text, source, null, message);
    }

    private void fail(BookingImportRepository.Job job, String text, String source, String draftJson, String message) {
        tx.executeWithoutResult(s -> {
            repository.finish(job.id(), job.tripId(), "FAILED", text, source, draftJson, null, message, clock.instant());
            notify(job, job.tripId(), "FAILED", "Buchung nicht lesbar", message, "/import");
        });
    }

    private void notify(BookingImportRepository.Job job, UUID tripId, String status, String title, String body, String url) {
        events.publish(new BookingImportFinished(null, job.id(), job.userId(), tripId, status, title, body, url, clock.instant()));
    }

    static String headline(BookingDraft draft) {
        if (!draft.flights().isEmpty()) {
            BookingDraft.Flight f = draft.flights().get(0);
            return "Flug " + f.from() + " → " + f.to() + " am " + f.departureDate().format(DAY);
        }
        if (!draft.journeys().isEmpty()) {
            BookingDraft.Journey j = draft.journeys().get(0);
            return journeyLabel(j.mode()) + " " + j.from() + " → " + j.to() + " am " + j.departureDate().format(DAY);
        }
        if (draft.stay() != null) {
            return draft.stay().name() + " ab " + draft.stay().checkInDate().format(DAY);
        }
        if (draft.car() != null) {
            return "Mietwagen ab " + draft.car().pickupDate().format(DAY);
        }
        BookingDraft.Ticket t = draft.tickets().get(0);
        return t.title() + " am " + t.date().format(DAY);
    }

    private BookingImportView view(BookingImportRepository.Job job) {
        List<BookingItem> items = List.of();
        if (job.result() != null) {
            try {
                items = List.of(json.readValue(job.result(), BookingItem[].class));
            } catch (RuntimeException e) {
                items = List.of();
            }
        }
        return new BookingImportView(job.id(), job.status(), job.tripId(), job.fileName(), job.source(), job.message(), items,
                job.createdAt(), job.finishedAt(), toConfirm(job), isRetryable(job));
    }

    private List<ConfirmItem> toConfirm(BookingImportRepository.Job job) {
        if (!"NEEDS_CONFIRMATION".equals(job.status()) || job.draft() == null) {
            return List.of();
        }
        BookingDraft draft = json.readValue(job.draft(), BookingDraft.class);
        List<ConfirmItem> out = new ArrayList<>();
        List<BookingDraft.Flight> flights = draft.flights() == null ? List.of() : draft.flights();
        for (int i = 0; i < flights.size(); i++) {
            BookingDraft.Flight f = flights.get(i);
            out.add(new ConfirmItem("FLIGHT", i, "Flug " + (f.number() == null ? "" : f.number() + " ") + f.from() + " → " + f.to(),
                    f.departureDate(), f.departureTime(), f.arrivalDate(), f.arrivalTime()));
        }
        List<BookingDraft.Journey> journeys = draft.journeys() == null ? List.of() : draft.journeys();
        for (int i = 0; i < journeys.size(); i++) {
            BookingDraft.Journey j = journeys.get(i);
            out.add(new ConfirmItem("JOURNEY", i, journeyLabel(j.mode()) + (j.number() == null ? "" : " " + j.number())
                    + " " + j.from() + " → " + j.to(), j.departureDate(), j.departureTime(), j.arrivalDate(), j.arrivalTime()));
        }
        return out;
    }
}
