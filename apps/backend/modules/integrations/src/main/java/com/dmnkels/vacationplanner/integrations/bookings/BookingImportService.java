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
import java.util.concurrent.ConcurrentHashMap;
import java.util.TreeMap;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Buchung importieren (#114): Bestätigung annehmen, gleich im Hintergrund auslesen und den Nutzer per Push zum Prüfen
 * bitten. Erst nach seiner Prüfung ({@link #enter}) entstehen Flüge, Bahn- und Fährfahrten, Unterkunft, Tickets und
 * Mietwagen in der Reise.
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

    /** {@code recognized}: was erkannt wurde („2 Flüge“); {@code hints}: Zahl der Angaben zum Ansehen – beides nur beim Prüfen. */
    public record BookingImportView(UUID id, String status, UUID tripId, String fileName, String source, String message,
                             List<BookingItem> items, Instant createdAt, Instant finishedAt, String recognized, int hints,
                             boolean retryable) {
    }

    /** Eine Angabe, die ein Mensch ansehen soll; ohne {@code field} gilt der Hinweis für den ganzen Beleg. */
    public record DraftHint(String field, String message) {
    }

    /** Alles für die Prüfansicht: der gelesene Text, die erkannte Buchung, Hinweise und Ortsnamen zu den Flughafen-Codes. */
    public record BookingDraftView(UUID id, String fileName, String source, UUID tripId, String text, BookingDraft draft,
                                   List<DraftHint> hints, Map<String, String> airports) {
    }

    public record EnterRequest(UUID tripId, BookingDraft draft) {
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
    /** Zum Prüfen offen; die letzten beiden stammen aus der Zeit vor der Prüfansicht. */
    private static final Set<String> REVIEWABLE = Set.of("NEEDS_REVIEW", "NEEDS_TRIP", "NEEDS_CONFIRMATION");
    /** Wird gerade eingetragen – ein doppelter Tipp legt nichts zweimal an. */
    private final Set<UUID> entering = ConcurrentHashMap.newKeySet();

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

    /** Gelesene Buchung zum Prüfen; in der Reise steht davon noch nichts. */
    public BookingDraftView draft(UUID userId, UUID importId) {
        BookingImportRepository.Job job = reviewable(userId, importId);
        BookingDraft draft = readDraft(job);
        BookingImports.Routes routePort = routes.getIfAvailable();
        Map<String, String> airports = new TreeMap<>();
        for (BookingDraft.Flight f : draft.flights()) {
            for (String code : new String[]{f.from(), f.to()}) {
                // So, wie der Beleg den Ort nennt („Mallorca“), findet man ihn dort auch wieder
                String place = code == null ? null : AirportNames.placeIn(job.text(), code).orElse(null);
                if (place != null) {
                    airports.put(code, place);
                } else if (routePort != null && code != null) {
                    routePort.airport(code).ifPresent(a -> airports.put(code, a.city() == null ? a.name() : a.city()));
                }
            }
        }
        return new BookingDraftView(job.id(), job.fileName(), job.source(), job.tripId(), job.text(), draft, hints(job, draft), airports);
    }

    /**
     * Die geprüfte und bei Bedarf korrigierte Buchung in die Reise eintragen. Fehlt etwas oder passen Zeiten nicht
     * zusammen, entsteht nichts und der Import bleibt zum Prüfen stehen.
     */
    public BookingImportView enter(UUID userId, UUID importId, EnterRequest request) {
        if (request == null || request.tripId() == null) {
            throw new IllegalArgumentException("Bitte eine Reise wählen.");
        }
        access.requireEdit(request.tripId(), userId);
        BookingDraft draft = BookingDraftRules.requireComplete(request.draft());
        if (!entering.add(importId)) {
            throw new IllegalStateException("Diese Buchung wird gerade eingetragen.");
        }
        try {
            create(reviewable(userId, importId), request.tripId(), draft);
        } finally {
            entering.remove(importId);
        }
        return view(repository.find(importId).orElseThrow());
    }

    /** Eine gelesene Buchung nicht übernehmen: Auftrag und gelesener Text werden gelöscht. */
    public void discard(UUID userId, UUID importId) {
        if (entering.contains(importId)) {
            throw new IllegalStateException("Diese Buchung wird gerade eingetragen.");
        }
        repository.delete(reviewable(userId, importId).id());
    }

    private BookingImportRepository.Job reviewable(UUID userId, UUID importId) {
        BookingImportRepository.Job job = repository.find(importId).filter(j -> j.userId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Import nicht gefunden: " + importId));
        if (!isReviewable(job)) {
            throw new IllegalStateException("Bei diesem Import gibt es nichts mehr zu prüfen.");
        }
        return job;
    }

    private static boolean isReviewable(BookingImportRepository.Job job) {
        return REVIEWABLE.contains(job.status()) && job.draft() != null;
    }

    private BookingDraft readDraft(BookingImportRepository.Job job) {
        return BookingDraftRules.withArrivalDates(json.readValue(job.draft(), BookingDraft.class));
    }

    private List<DraftHint> hints(BookingImportRepository.Job job, BookingDraft draft) {
        return BookingDraftRules.hints(draft, job.text(), LocalDate.ofInstant(job.createdAt(), clock.getZone())).stream()
                .map(h -> new DraftHint(h.field(), h.message())).toList();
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
            for (BookingImportRepository.Job job : repository.requeueInProgress()) {
                log.warn("[bookings] Import {} zweimal unterbrochen, kein weiterer Versuch", job.id());
                fail(job, null, null, "Die Auswertung ist zweimal abgebrochen. Bitte von Hand eintragen.");
            }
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
        repository.releaseReviewsOfTrip(tripId);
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
        Predicate<String> isAirport = code -> routePort != null && routePort.airport(code).isPresent();
        BookingFacts facts = BookingFacts.of(text.text(), today, isAirport);
        if (AdvertRules.isAdvert(text.text(), facts)) {
            fail(job, text.text(), text.source(), "Das sieht nach Werbung aus: Es steht keine Buchungsnummer darin. Wenn es doch eine Buchung ist, bitte von Hand eintragen.");
            return;
        }
        Optional<BookingDraft> draft;
        try {
            draft = reader.read(text.text(), facts, FlightRows.of(text.text(), today, isAirport));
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
        String draftJson = json.writeValueAsString(settled);
        tx.executeWithoutResult(s -> {
            repository.finish(job.id(), tripId, "NEEDS_REVIEW", text.text(), text.source(), draftJson, null, null, clock.instant());
            notify(job, tripId, "NEEDS_REVIEW", "Buchung prüfen", headline(settled) + " – bitte prüfen und eintragen.",
                    "/import/" + job.id());
        });
    }

    /** Die geprüften Einträge anlegen. Nichts Neues oder unpassende Zeiten: Ausnahme, der Import bleibt zum Prüfen stehen. */
    private void create(BookingImportRepository.Job job, UUID tripId, BookingDraft draft) {
        String text = job.text() == null ? "" : job.text();
        String source = job.source();
        TripFact fact = trips.factOfOrDefault(tripId);
        List<BookingItem> items = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        BookingImports.Routes routePort = routes.getIfAvailable();
        BookingImports.Stays stayPort = stays.getIfAvailable();
        String note = "SCAN".equals(source) ? "Aus Scan übernommen." : "Aus Bestätigung übernommen.";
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
                for (String code : List.of(f.from(), f.to())) {
                    if (routePort.airport(code).isEmpty()) {
                        throw new IllegalArgumentException("Den Flughafen " + code + " kenne ich nicht.");
                    }
                }
                Optional<OffsetDateTime[]> times = flightTimes(routePort, f);
                if (times.isEmpty()) {
                    unclearTimes.add("Flug " + f.from() + " → " + f.to() + " (" + readTimes(f.departureDate(), f.departureTime(),
                            f.arrivalDate(), f.arrivalTime()) + ")");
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
                        unclearTimes.add(label + " " + j.from() + " → " + j.to() + " (" + readTimes(j.departureDate(),
                                j.departureTime(), j.arrivalDate(), j.arrivalTime()) + ")");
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
        if (!unclearTimes.isEmpty()) {
            throw new IllegalArgumentException("Diese Zeiten passen nicht zusammen: " + String.join("; ", unclearTimes) + ".");
        }
        // Jeder Eintrag in einer eigenen Transaktion: Ein Fehler bei einem Eintrag rollt nicht den ganzen Import zurück
        // und markiert die gemeinsame Transaktion nicht als „nur Rollback“.
        for (Runnable w : work) {
            try {
                tx.executeWithoutResult(s -> w.run());
            } catch (RuntimeException e) {
                log.warn("[bookings] Import {}: Eintrag nicht angelegt: {}", job.id(), e.toString());
                boolean plain = e instanceof IllegalArgumentException || e instanceof IllegalStateException;
                notes.add("Ein Eintrag ließ sich nicht anlegen" + (!plain || e.getMessage() == null ? "." : ": " + e.getMessage()));
            }
        }
        String message = notes.isEmpty() ? null : String.join(" ", notes);
        if (items.isEmpty()) {
            throw new IllegalStateException(message == null ? "Nichts Neues zum Eintragen." : message);
        }
        repository.finish(job.id(), tripId, "DONE", job.text(), source, json.writeValueAsString(draft), json.writeValueAsString(items),
                message, clock.instant());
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
            return "Flug " + or(f.from()) + " → " + or(f.to()) + on(" am ", f.departureDate());
        }
        if (!draft.journeys().isEmpty()) {
            BookingDraft.Journey j = draft.journeys().get(0);
            return journeyLabel(j.mode()) + " " + j.from() + " → " + j.to() + on(" am ", j.departureDate());
        }
        if (draft.stay() != null) {
            return (draft.stay().name() == null ? "Unterkunft" : draft.stay().name()) + on(" ab ", draft.stay().checkInDate());
        }
        if (draft.car() != null) {
            return "Mietwagen" + on(" ab ", draft.car().pickupDate());
        }
        BookingDraft.Ticket t = draft.tickets().get(0);
        return t.title() + on(" am ", t.date());
    }

    private static String or(String place) {
        return place == null ? "?" : place;
    }

    private static String on(String word, LocalDate day) {
        return day == null ? "" : word + day.format(DAY);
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
        boolean open = isReviewable(job);
        BookingDraft draft = open ? readDraft(job) : null;
        return new BookingImportView(job.id(), open ? "NEEDS_REVIEW" : job.status(), job.tripId(), job.fileName(), job.source(),
                open ? null : job.message(), items, job.createdAt(), job.finishedAt(), open ? recognized(draft) : null,
                open ? hints(job, draft).size() : 0, isRetryable(job));
    }

    /** Was erkannt wurde, für die Liste: „2 Flüge, 1 Unterkunft“. */
    static String recognized(BookingDraft d) {
        List<String> parts = new ArrayList<>();
        count(parts, d.flights().size(), "Flug", "Flüge");
        count(parts, d.journeys().size(), "Fahrt", "Fahrten");
        count(parts, d.stay() == null ? 0 : 1, "Unterkunft", "Unterkünfte");
        count(parts, d.tickets().size(), "Ticket", "Tickets");
        count(parts, d.car() == null ? 0 : 1, "Mietwagen", "Mietwagen");
        return String.join(", ", parts);
    }

    private static void count(List<String> parts, int n, String one, String many) {
        if (n > 0) {
            parts.add(n + " " + (n == 1 ? one : many));
        }
    }
}
