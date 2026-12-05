package com.dmnkels.vacationplanner.integrations.exchange;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Tageskurse zwischen zwei beliebigen Währungen der EZB-Liste (#110), über den Euro gerechnet.
 *
 * <p>Die Kurse bleiben 6 Stunden im Speicher; danach wird neu gefragt. Ist die EZB dann nicht erreichbar, gilt
 * weiter der letzte Stand – das Datum in der Antwort zeigt, von wann er ist. Die App nutzt den Kurs nur als
 * Vorschlag: Ein von Hand eingetragener Kurs geht immer vor.
 */
@Service
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);
    static final Duration MAX_AGE = Duration.ofHours(6);
    /** Genug Stellen für Yen → Euro (0,00…) ohne Rundungsfehler in Cent-Beträgen. */
    private static final MathContext PRECISION = new MathContext(10, RoundingMode.HALF_UP);

    /** Ein Kurs: 1 {@code from} = {@code rate} {@code to}, festgestellt am {@code date}. */
    public record Rate(String from, String to, BigDecimal rate, LocalDate date, String source) {
    }

    private final EcbClient client;
    private final Clock clock;
    private volatile EcbRates current;
    private volatile Instant fetchedAt;

    public ExchangeRateService(EcbClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    /**
     * @throws IllegalArgumentException          bei ungültigem Code oder einer Währung, die die EZB nicht führt
     * @throws ExchangeRatesUnavailableException wenn es weder aktuelle noch frühere Kurse gibt
     */
    public Rate rate(String from, String to) {
        String f = code(from);
        String t = code(to);
        EcbRates rates = rates();
        BigDecimal fromPerEur = rates.perEur(f);
        BigDecimal toPerEur = rates.perEur(t);
        if (fromPerEur == null || toPerEur == null) {
            throw new IllegalArgumentException("Für " + (fromPerEur == null ? f : t) + " gibt es keinen Tageskurs der EZB.");
        }
        BigDecimal rate = f.equals(t) ? BigDecimal.ONE : toPerEur.divide(fromPerEur, PRECISION);
        return new Rate(f, t, rate.stripTrailingZeros(), rates.date(), "EZB");
    }

    private EcbRates rates() {
        EcbRates known = current;
        Instant at = fetchedAt;
        Instant now = clock.instant();
        if (known != null && at != null && at.plus(MAX_AGE).isAfter(now)) {
            return known;
        }
        synchronized (this) {
            if (current != null && fetchedAt.plus(MAX_AGE).isAfter(now)) {
                return current;
            }
            try {
                EcbRates fresh = client.latest();
                fetchedAt = now; // vor current setzen: der schnelle Weg oben liest current ohne Sperre
                current = fresh;
                return fresh;
            } catch (RuntimeException e) {
                if (current != null) {
                    log.warn("[ecb] nicht erreichbar, nutze Kurse vom {}: {}", current.date(), e.getMessage());
                    // nicht bei jeder Anfrage erneut warten: in einer Stunde wieder versuchen
                    fetchedAt = now.minus(MAX_AGE).plus(Duration.ofHours(1));
                    return current;
                }
                throw new ExchangeRatesUnavailableException("Tageskurse der EZB gerade nicht erreichbar.", e);
            }
        }
    }

    private static String code(String currency) {
        String c = currency == null ? "" : currency.trim().toUpperCase(Locale.ROOT);
        if (!c.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Währung als ISO-4217-Code angeben, z. B. EUR.");
        }
        return c;
    }
}
