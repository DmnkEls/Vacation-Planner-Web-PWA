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

    public NightNoteService(NoteRepository repository, ObjectProvider<NoteMaker> makers, TextUnderstanding llm, ObjectMapper json,
                            Clock clock,
                            @Value("${app.notes.per-night:300}") int perNight,
                            @Value("${app.menus.zone:Europe/Berlin}") String nightZone,
                            @Value("${app.notes.last-hour:6}") int lastHour) {
        this.repository = repository;
        this.makers = makers;
        this.llm = llm;
        this.json = json;
        this.clock = clock;
        this.perNight = perNight;
        this.nightZone = ZoneId.of(nightZone);
        this.lastHour = lastHour;
    }

    /** Vormerken; ein Ergebnis jünger als {@code keep} bleibt stehen. */
    public void request(String kind, String subject, JsonNode input, Duration keep) {
        Instant now = clock.instant();
        repository.enqueue(kind, subject, json.writeValueAsString(input), now, now.minus(keep));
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

    /** Abarbeiten bis {@code until}; {@code false}, wenn kein Modell da ist oder schon ein Lauf unterwegs ist. */
    public boolean run(Instant until) {
        if (!llm.available() || !running.compareAndSet(false, true)) {
            return false;
        }
        int done = 0;
        try {
            for (NoteRepository.Row row : repository.due(perNight)) {
                if (!clock.instant().isBefore(until)) {
                    break;
                }
                work(row);
                done++;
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
