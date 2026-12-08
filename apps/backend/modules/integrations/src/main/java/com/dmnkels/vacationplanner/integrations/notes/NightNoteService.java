package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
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
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Nachtaufträge für das Sprachmodell (#108): tagsüber vormerken, nachts ab 3:30 Uhr nacheinander abarbeiten.
 * Was das Modell liefert, prüft der jeweilige {@link NoteMaker}; harte Fakten kommen nie aus dem Modell.
 */
@Service
public class NightNoteService {

    private static final Logger log = LoggerFactory.getLogger(NightNoteService.class);

    /** Ergebnis für die App; {@code result} null, solange nichts da ist. */
    public record Note(String subject, String status, JsonNode result, Instant madeAt) {
    }

    private final NoteRepository repository;
    private final ObjectProvider<NoteMaker> makers; // erst beim Abarbeiten auflösen: die Arten nutzen diesen Dienst selbst
    private final TextUnderstanding llm;
    private final ObjectMapper json;
    private final Clock clock;
    private final int perNight;
    private final ZoneId nightZone;
    private final int lastHour;
    private final AtomicBoolean running = new AtomicBoolean();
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
        repository.enqueue(kind, subject, json.writeValueAsString(input), now, now.minus(keep));
        soon();
    }

    /**
     * Startet einen kurzen Lauf im Hintergrund, wenn Aufträge offen sind (#151). Läuft schon einer, nimmt der den neuen
     * Auftrag mit; ohne Sprachmodell oder mit {@code app.notes.immediate=false} bleibt es beim Nachtlauf.
     */
    void soon() {
        if (!immediate || !llm.available() || running.get()) {
            return;
        }
        Thread.ofVirtual().name("notes-soon").start(() -> {
            try {
                run(Instant.MAX); // bis nichts mehr offen ist: ein Lauf dauert auf dem NAS Stunden, die Zeit spielt keine Rolle
            } catch (RuntimeException e) {
                log.warn("[notes] Lauf im Hintergrund fehlgeschlagen: {}", e.getMessage());
            }
        });
    }

    public List<Note> find(String kind, Collection<String> subjects) {
        return repository.find(kind, subjects).stream()
                .map(r -> new Note(r.subject(), r.status(), parse(r.result()), r.madeAt()))
                .toList();
    }

    /** Ob nachts überhaupt jemand die Aufträge abarbeitet – sonst zeigt die App keinen „heute Nacht“-Hinweis. */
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
     * schon ein Lauf unterwegs ist. Die offenen Aufträge werden nach jedem Durchgang neu gelesen, damit auch Aufträge
     * drankommen, die während eines langen Auftrags dazugekommen sind.
     */
    public boolean run(Instant until) {
        if (!llm.available() || !running.compareAndSet(false, true)) {
            return false;
        }
        int done = 0;
        try {
            while (clock.instant().isBefore(until)) {
                List<NoteRepository.Row> due = repository.due(perNight);
                if (due.isEmpty()) {
                    break;
                }
                for (NoteRepository.Row row : due) {
                    if (!clock.instant().isBefore(until)) {
                        break;
                    }
                    work(row); // setzt den Status auf OK oder EMPTY, der Auftrag ist danach nicht mehr offen
                    done++;
                }
            }
        } finally {
            running.set(false);
            log.info("[notes] Lauf: {} Aufträge für das Sprachmodell erledigt", done);
        }
        return true;
    }

    void work(NoteRepository.Row row) {
        NoteMaker maker = makers.orderedStream().filter(m -> m.kind().equals(row.kind())).findFirst().orElse(null);
        JsonNode result = null;
        if (maker != null) {
            try {
                result = maker.make(json.readTree(row.input())).orElse(null);
            } catch (RuntimeException e) {
                log.warn("[notes] {} {} fehlgeschlagen: {}", row.kind(), row.subject(), e.getMessage());
            }
        }
        repository.save(row.kind(), row.subject(), result == null ? "EMPTY" : "OK",
                result == null ? null : json.writeValueAsString(result), clock.instant());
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
