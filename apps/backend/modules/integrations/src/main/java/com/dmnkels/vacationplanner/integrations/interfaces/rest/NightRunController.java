package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.menus.MenuService;
import com.dmnkels.vacationplanner.integrations.notes.NightNoteService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * „Jetzt auswerten“ (#46): startet Speisekarten und Nachtaufträge sofort statt erst nachts – zum Ausprobieren. Läuft
 * höchstens {@value #MINUTES} Minuten im Hintergrund und höchstens einmal je halbe Stunde.
 */
@RestController
@RequestMapping("/api/v1/night-runs")
public class NightRunController {

    static final int MINUTES = 30;
    static final Duration PAUSE = Duration.ofMinutes(30);

    /** {@code available}: Sprachmodell eingerichtet; {@code startedAt}: letzter Start von Hand. */
    public record NightRunState(boolean available, Instant startedAt) {
    }

    private final MenuService menus;
    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final Clock clock;
    private final AtomicReference<Instant> last = new AtomicReference<>();

    public NightRunController(MenuService menus, NightNoteService notes, TextUnderstanding llm, Clock clock) {
        this.menus = menus;
        this.notes = notes;
        this.llm = llm;
        this.clock = clock;
    }

    @GetMapping
    public NightRunState state() {
        return new NightRunState(llm.available(), last.get());
    }

    @PostMapping
    public ResponseEntity<NightRunState> start() {
        Instant now = clock.instant();
        Instant before = last.get();
        if (!llm.available()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(state());
        }
        if ((before != null && before.plus(PAUSE).isAfter(now)) || !last.compareAndSet(before, now)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(state());
        }
        Instant until = now.plus(Duration.ofMinutes(MINUTES));
        Thread.ofVirtual().name("night-run").start(() -> {
            menus.run(until);
            notes.run(until);
        });
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(state());
    }
}
