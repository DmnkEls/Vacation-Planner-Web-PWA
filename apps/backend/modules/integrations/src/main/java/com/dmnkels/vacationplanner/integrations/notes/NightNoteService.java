package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.wiki.WikiUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Hintergrundaufträge (#108): vormerken und nacheinander abarbeiten, in zwei Bahnen. Was ohne Sprachmodell geht,
 * wartet nicht auf das Modell, das auf dem NAS Minuten bis Stunden rechnet. Was das Modell liefert, prüft der
 * jeweilige {@link NoteMaker}; harte Fakten kommen nie aus dem Modell.
 */
@Service
public class NightNoteService {

    private static final Logger log = LoggerFactory.getLogger(NightNoteService.class);

    /** Ein leeres Ergebnis wird nach dieser Zeit noch einmal versucht, wenn die App wieder danach fragt. */
    static final Duration RETRY_EMPTY = Duration.ofDays(7);
    /** So oft darf ein Auftrag an Ausfällen scheitern, dann gilt er als leer. */
    static final int MAX_FAILURES = 5;

    /** Ergebnis für die App; {@code result} null, solange nichts da ist. */
    public record Note(String subject, String status, JsonNode result, Instant madeAt) {
    }

    /** {@code running}: ein Lauf ist unterwegs; {@code asked}: seitdem kam etwas dazu, also danach noch einmal nachsehen. */
    private record Lane(boolean model, AtomicBoolean running, AtomicBoolean asked) {
        Lane(boolean model) {
            this(model, new AtomicBoolean(), new AtomicBoolean());
        }
    }

    private final NoteRepository repository;
    private final ObjectProvider<NoteMaker> makers; // erst beim Abarbeiten auflösen: die Arten nutzen diesen Dienst selbst
    private final TextUnderstanding llm;
    private final ObjectMapper json;
    private final Clock clock;
    private final int perNight;
    private final ZoneId nightZone;
    private final int lastHour;
    private final Lane modelLane = new Lane(true);
    private final Lane plainLane = new Lane(false);
    /** Wie oft ein Auftrag schon an einem vorübergehenden Fehler gescheitert ist, je Art und Gegenstand. */
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    /** Neue Aufträge gleich im Hintergrund abarbeiten statt bis zur Nacht zu warten (#151). */
    private final boolean immediate;

    public NightNoteService(NoteRepository repository, ObjectProvider<NoteMaker> makers, TextUnderstanding llm, ObjectMapper json,
                            Clock clock,
                            @Value("${app.notes.per-night:300}") int perNight,
                            @Value("${app.menus.zone:Europe/Berlin}") String nightZone,
                            @Value("${app.notes.last-hour:6}") int lastHour,
                            @Value("${app.notes.immediate:true}") boolean immediate) {
        this.repository = repository;
        this.makers = makers;
        this.llm = llm;
        this.json = json;
        this.clock = clock;
        this.perNight = perNight;
        this.nightZone = ZoneId.of(nightZone);
        this.lastHour = lastHour;
        this.immediate = immediate;
    }

    /** Vormerken; ein Ergebnis jünger als {@code keep} bleibt stehen. */
    public void request(String kind, String subject, JsonNode input, Duration keep) {
        Instant now = clock.instant();
        repository.enqueue(kind, subject, json.writeValueAsString(input), now, now.minus(keep),
                now.minus(keep.compareTo(RETRY_EMPTY) < 0 ? keep : RETRY_EMPTY));
        soon();
    }

    /**
     * Startet kurze Läufe im Hintergrund (#151), auch regelmäßig: So kommen Aufträge wieder dran, die an einem Ausfall
     * gescheitert oder beim Neustart liegen geblieben sind. Läuft eine Bahn schon, nimmt sie neue Aufträge mit; mit
     * {@code app.notes.immediate=false} bleibt es beim Nachtlauf.
     */
    @Scheduled(initialDelayString = "${app.notes.retry:PT5M}", fixedDelayString = "${app.notes.retry:PT5M}")
    void soon() {
        if (!immediate) {
            return;
        }
        start(plainLane);
        if (llm.available()) {
            start(modelLane);
        }
    }

    private void start(Lane lane) {
        lane.asked().set(true);
        if (lane.running().get()) {
            return;
        }
        Thread.ofVirtual().name(lane.model() ? "notes-model" : "notes-plain").start(() -> {
            try {
                while (lane.asked().getAndSet(false)) {
                    work(lane, Instant.MAX); // bis nichts mehr offen ist: ein Lauf dauert auf dem NAS Stunden, die Zeit spielt keine Rolle
                }
            } catch (RuntimeException e) {
                log.warn("[notes] Lauf im Hintergrund fehlgeschlagen: {}", e.getMessage());
            }
        });
    }

    /** Wartet höchstens {@code max}, bis keiner dieser Aufträge mehr offen ist – für Arten, die ohne Modell in Sekunden fertig sind. */
    public void await(String kind, Collection<String> subjects, Duration max) {
        long end = System.nanoTime() + max.toNanos();
        try {
            while (System.nanoTime() < end && repository.find(kind, subjects).stream().anyMatch(r -> r.status().equals("QUEUED"))) {
                Thread.sleep(150);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public List<Note> find(String kind, Collection<String> subjects) {
        return repository.find(kind, subjects).stream()
                .map(r -> {
                    JsonNode result = parse(r.result());
                    // ein älteres Ergebnis gilt weiter, bis das neue da ist
                    return new Note(r.subject(), result == null ? r.status() : "OK", result, r.madeAt());
                })
                .toList();
    }

    /** Ob ein Sprachmodell da ist, das Aufträge abarbeitet – sonst wartet die App nicht darauf. */
    public boolean active() {
        return llm.available();
    }

    @Scheduled(cron = "${app.notes.cron:0 30 3 * * *}", zone = "${app.menus.zone:Europe/Berlin}")
    public void nightly() {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(nightZone));
        run(now.withHour(lastHour).withMinute(0).withSecond(0).withNano(0).toInstant());
    }

    /**
     * Abarbeiten, bis nichts mehr offen ist oder {@code until} erreicht ist; {@code false}, wenn kein Modell da ist oder
     * dessen Bahn schon läuft.
     */
    public boolean run(Instant until) {
        work(plainLane, until);
        return llm.available() && work(modelLane, until);
    }

    /**
     * Eine Bahn abarbeiten. Die offenen Aufträge werden nach jedem Durchgang neu gelesen, damit auch die drankommen, die
     * inzwischen dazugekommen sind. Antwortet das Modell oder Wikipedia nicht, endet der Lauf; der nächste versucht es wieder.
     */
    private boolean work(Lane lane, Instant until) {
        if (!lane.running().compareAndSet(false, true)) {
            return false;
        }
        int done = 0;
        try {
            Map<String, NoteMaker> kinds = makers.orderedStream().filter(m -> m.needsModel() == lane.model())
                    .collect(Collectors.toMap(NoteMaker::kind, m -> m));
            boolean answering = true;
            while (answering && clock.instant().isBefore(until)) {
                List<NoteRepository.Row> due = repository.due(kinds.keySet(), perNight);
                if (due.isEmpty()) {
                    break;
                }
                for (NoteRepository.Row row : due) {
                    if (!clock.instant().isBefore(until)) {
                        break;
                    }
                    answering = work(row, kinds.get(row.kind()));
                    if (!answering) {
                        break;
                    }
                    done++;
                }
            }
        } finally {
            lane.running().set(false);
            if (done > 0) {
                log.info("[notes] Lauf {}: {} Aufträge erledigt", lane.model() ? "mit Sprachmodell" : "ohne Sprachmodell", done);
            }
        }
        return true;
    }

    /** {@code false}, wenn gerade niemand antwortet: Der Auftrag bleibt offen und stellt sich hinten an. */
    boolean work(NoteRepository.Row row, NoteMaker maker) {
        String key = row.kind() + ' ' + row.subject();
        JsonNode result = null;
        try {
            result = maker.make(json.readTree(row.input())).orElse(null);
        } catch (LlmUnavailableException | WikiUnavailableException e) {
            if (failures.merge(key, 1, Integer::sum) < MAX_FAILURES) {
                log.info("[notes] {} später noch einmal: {}", key, e.getMessage());
                repository.postpone(row.kind(), row.subject(), clock.instant());
                return false;
            }
            log.warn("[notes] {} nach {} Versuchen aufgegeben: {}", key, MAX_FAILURES, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("[notes] {} fehlgeschlagen: {}", key, e.getMessage());
        }
        failures.remove(key);
        repository.save(row.kind(), row.subject(), result == null ? "EMPTY" : "OK",
                result == null ? null : json.writeValueAsString(result), clock.instant());
        return true;
    }

    private JsonNode parse(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return json.readTree(raw);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Text für Eingaben kürzen und von Steuerzeichen befreien. */
    public static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
