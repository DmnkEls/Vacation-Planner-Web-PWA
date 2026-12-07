package com.dmnkels.vacationplanner.integrations;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wiederholte Ausfälle externer Dienste (ADR-0027): Einzelne Fehler sind bei öffentlichen Diensten normal und bleiben
 * Warnungen. Scheitern {@value #THRESHOLD} Aufrufe eines Dienstes hintereinander, schreibt diese Klasse einen
 * ERROR – den bekommt Sentry. Solange der Ausfall anhält, höchstens einmal je Stunde; nach dem nächsten Erfolg eine
 * Info „wieder erreichbar“.
 */
public final class Outages {

    private static final Logger log = LoggerFactory.getLogger(Outages.class);
    static final int THRESHOLD = 3;
    static final long REPEAT_MS = 60 * 60 * 1000L;

    private record State(int failures, long reportedAt) {
    }

    private static final Map<String, State> STATES = new ConcurrentHashMap<>();

    private Outages() {
    }

    public static void ok(String service) {
        State before = STATES.remove(service);
        if (before != null && before.reportedAt() > 0) {
            log.info("[outage] {} wieder erreichbar", service);
        }
    }

    public static void failed(String service, Throwable cause) {
        long now = System.currentTimeMillis();
        State next = STATES.merge(service, new State(1, 0), (old, one) -> new State(old.failures() + 1, old.reportedAt()));
        if (next.failures() >= THRESHOLD && now - next.reportedAt() >= REPEAT_MS) {
            STATES.put(service, new State(next.failures(), now));
            log.error("[outage] {} {} Mal hintereinander nicht erreichbar: {}", service, next.failures(),
                    cause == null ? "?" : cause.getClass().getSimpleName() + ": " + shorten(cause.getMessage()));
        }
    }

    /** Nur für Tests. */
    static int failures(String service) {
        State s = STATES.get(service);
        return s == null ? 0 : s.failures();
    }

    private static String shorten(String message) {
        if (message == null) {
            return "";
        }
        String m = message.replaceAll("\\s+", " ");
        return m.length() > 300 ? m.substring(0, 300) + "…" : m;
    }
}
