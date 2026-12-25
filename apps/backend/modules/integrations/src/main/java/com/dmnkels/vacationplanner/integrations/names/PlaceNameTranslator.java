package com.dmnkels.vacationplanner.integrations.names;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Deutsche Bezeichnung oder lateinische Umschrift eines Ortsnamens in fremder Schrift (#146-Folge): für Aktivitäten,
 * bei denen OSM keinen lesbaren Namen hat. Zuerst zählt Wikidata ({@link WikidataNames}), sonst die feste Umschrift
 * ({@link Romanizer}), sonst bleibt der Originalname. Das Sprachmodell hilft hier nicht: Auf dem NAS antwortet es nicht,
 * solange jemand wartet, und ob es chinesische Zeichen richtig liest, zeigt keine Gegenprobe („金城楼“ ist Kinjōrō,
 * nicht „Jinchenglou“).
 */
@Component
public class PlaceNameTranslator {

    private static final Logger log = LoggerFactory.getLogger(PlaceNameTranslator.class);

    static final int MAX_INPUT = 200;
    /** Wie lange eine Anfrage höchstens auf Wikidata wartet. */
    static final Duration WAIT = Duration.ofSeconds(10);
    private static final Pattern NON_LATIN = Pattern.compile(".*[^\\x00-\\x7F\\p{IsLatin}\\p{Punct}\\s\\d].*");

    private final WikidataNames names;
    private Duration wait = WAIT;

    public PlaceNameTranslator(WikidataNames names) {
        this.names = names;
    }

    void waitFor(Duration wait) {
        this.wait = wait;
    }

    /** Leer, wenn der Name schon lesbar ist oder seine Lesung nicht feststeht. */
    public Optional<String> translate(String name) {
        String input = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        if (input.isEmpty() || input.length() > MAX_INPUT || !NON_LATIN.matcher(input).matches() || mostlyLatin(input)) {
            return Optional.empty();
        }
        Optional<String> known = known(input);
        return known.isPresent() ? known : Romanizer.romanize(input);
    }

    private Optional<String> known(String input) {
        try {
            return CompletableFuture.supplyAsync(() -> names.find(input), Thread::startVirtualThread).get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            log.info("[names] Wikidata antwortet nicht: {}", e.toString());
        }
        return Optional.empty();
    }

    /** „護国神社 Gokoku-jinja“ lässt sich schon lesen. */
    private static boolean mostlyLatin(String name) {
        Map<Boolean, Long> letters = name.codePoints().filter(Character::isLetter).boxed()
                .collect(Collectors.partitioningBy(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN, Collectors.counting()));
        return letters.get(true) > letters.get(false);
    }
}
