package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.wiki.WikiUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/** Zwei Bahnen (#108): Was kein Modell braucht, wartet nicht darauf, und ein Ausfall wird kein leeres Ergebnis. */
class NightNoteServiceTest {

    static final ObjectMapper JSON = JsonMapper.builder().build();
    static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    /** Tabelle im Speicher, in der Reihenfolge der Anforderung. */
    static final class MemoryRepository extends NoteRepository {
        final Map<String, Row> rows = new LinkedHashMap<>();

        MemoryRepository() {
            super(null);
        }

        @Override public List<Row> find(String kind, Collection<String> subjects) {
            return rows.values().stream().filter(r -> r.kind().equals(kind) && subjects.contains(r.subject())).toList();
        }
        @Override public void enqueue(String kind, String subject, String input, Instant now, Instant stale, Instant empty) {
            rows.putIfAbsent(kind + subject, new Row(kind, subject, input, "QUEUED", null, now, null));
        }
        @Override public List<Row> due(Collection<String> kinds, int limit) {
            return rows.values().stream().filter(r -> r.status().equals("QUEUED") && kinds.contains(r.kind())).limit(limit).toList();
        }
        @Override public void postpone(String kind, String subject, Instant now) {
            rows.put(kind + subject, rows.remove(kind + subject));
        }
        @Override public void save(String kind, String subject, String status, String result, Instant at) {
            rows.computeIfPresent(kind + subject, (k, r) -> new Row(kind, subject, r.input(), status, result, r.requestedAt(), at));
        }
    }

    record Maker(String kind, boolean needsModel, Function<JsonNode, Optional<JsonNode>> work) implements NoteMaker {
        @Override public Optional<JsonNode> make(JsonNode input) {
            return work.apply(input);
        }
    }

    final MemoryRepository table = new MemoryRepository();
    final List<String> done = new ArrayList<>();
    boolean model = true;

    NightNoteService service(NoteMaker... makers) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        for (NoteMaker m : makers) {
            beans.addBean(m.kind(), m);
        }
        TextUnderstanding llm = new TextUnderstanding() {
            @Override public boolean available() { return model; }
            @Override public Optional<JsonNode> structured(Task task) { return Optional.empty(); }
        };
        return new NightNoteService(table, beans.getBeanProvider(NoteMaker.class), llm, JSON, Clock.fixed(NOW, ZoneOffset.UTC), 50, "Europe/Berlin", 6, false);
    }

    Optional<JsonNode> ok(JsonNode input) {
        done.add(input.path("n").asString());
        return Optional.of(JSON.createObjectNode().put("ok", true));
    }

    static JsonNode input(String n) {
        return JSON.createObjectNode().put("n", n);
    }

    @Test
    void ohneModellLaeuftNurWasKeinsBraucht() {
        model = false;
        NightNoteService notes = service(new Maker("MODELL", true, this::ok), new Maker("WIKI", false, this::ok));
        notes.request("MODELL", "a", input("a"), Duration.ofDays(1));
        notes.request("WIKI", "b", input("b"), Duration.ofDays(1));

        assertThat(notes.run(Instant.MAX)).isFalse();

        assertThat(done).containsExactly("b");
        assertThat(notes.find("MODELL", List.of("a")).getFirst().status()).isEqualTo("QUEUED");
        assertThat(notes.find("WIKI", List.of("b")).getFirst().status()).isEqualTo("OK");
    }

    @Test
    void ausfallLaesstDenAuftragOffenUndErKommtBeimNaechstenLaufWiederDran() {
        boolean[] down = {true};
        NightNoteService notes = service(new Maker("WIKI", false, in -> {
            if (down[0]) {
                throw new WikiUnavailableException("429", null);
            }
            return ok(in);
        }));
        notes.request("WIKI", "a", input("a"), Duration.ofDays(1));

        notes.run(Instant.MAX);
        assertThat(notes.find("WIKI", List.of("a")).getFirst().status()).as("kein leeres Ergebnis für Monate").isEqualTo("QUEUED");

        down[0] = false;
        notes.run(Instant.MAX);
        assertThat(notes.find("WIKI", List.of("a")).getFirst().status()).isEqualTo("OK");
    }

    @Test
    void einAuftragDerImmerScheitertHaeltDieAnderenNichtAufUndGiltAmEndeAlsLeer() {
        NightNoteService notes = service(new Maker("MODELL", true, in -> {
            if (in.path("n").asString().equals("gift")) {
                throw new LlmUnavailableException("Zeitlimit", null);
            }
            return ok(in);
        }));
        notes.request("MODELL", "1", input("gift"), Duration.ofDays(1));
        notes.request("MODELL", "2", input("gut"), Duration.ofDays(1));

        for (int i = 0; i < NightNoteService.MAX_FAILURES; i++) {
            notes.run(Instant.MAX);
        }

        assertThat(done).containsExactly("gut");
        assertThat(notes.find("MODELL", List.of("1")).getFirst().status()).isEqualTo("EMPTY");
    }

    @Test
    void altesErgebnisGiltBisDasNeueDaIst() {
        table.rows.put("WIKIa", new NoteRepository.Row("WIKI", "a", "{}", "QUEUED", "{\"ok\":1}", NOW, NOW.minusSeconds(99)));
        assertThat(service().find("WIKI", List.of("a")).getFirst().status()).isEqualTo("OK");
    }
}
