package com.dmnkels.vacationplanner.itinerary.infrastructure.airports;

import com.dmnkels.vacationplanner.itinerary.domain.Airport;
import com.dmnkels.vacationplanner.itinerary.domain.AirportDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Das Flughafen-Verzeichnis: ein Auszug aus OurAirports (`airports.csv`, gemeinfrei, ADR-0015) mit den
 * 8.800 Flughäfen (groß, mittel, klein), die einen IATA-Code haben – ohne Heliports und Wasserflugplätze.
 * Spalten {@code iata,name,city,country,latitude,longitude}.
 * Wird einmal beim Start gelesen und liegt dann im Speicher; keine Netzwerk-Aufrufe, keine Fahrplanauskunft.
 */
@Component
public class CsvAirportDirectory implements AirportDirectory {

    private static final Logger log = LoggerFactory.getLogger(CsvAirportDirectory.class);
    private static final String RESOURCE = "airports/airports-iata.csv";

    private final Map<String, Airport> byCode;

    public CsvAirportDirectory() {
        this.byCode = load(new ClassPathResource(RESOURCE));
    }

    @Override
    public Optional<Airport> findByCode(String iata) {
        if (iata == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byCode.get(iata.trim().toUpperCase(Locale.ROOT)));
    }

    /** Anzahl der Flughäfen im Verzeichnis – für Logs und Tests. */
    public int size() {
        return byCode.size();
    }

    private static Map<String, Airport> load(ClassPathResource resource) {
        Map<String, Airport> result = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            boolean header = true;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (header) {
                    header = false;
                    continue;
                }
                List<String> columns = CsvLine.parse(line);
                if (columns.size() < 6 || columns.get(0).isBlank()) {
                    continue;
                }
                Airport airport = new Airport(columns.get(0).trim(), columns.get(1).trim(), columns.get(2).trim(),
                        columns.get(3).trim(), new BigDecimal(columns.get(4)), new BigDecimal(columns.get(5)));
                result.put(airport.iata(), airport);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Flughafen-Verzeichnis " + RESOURCE + " kann nicht gelesen werden.", e);
        }
        log.info("Flughafen-Verzeichnis geladen: {} Flughäfen mit IATA-Code", result.size());
        return Map.copyOf(result);
    }

    /** Zerlegt eine Zeile einer CSV-Datei nach RFC 4180: Felder in Anführungszeichen dürfen Kommas und "" enthalten. */
    static final class CsvLine {

        private CsvLine() {
        }

        static List<String> parse(String line) {
            ArrayList<String> fields = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            boolean quoted = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (quoted) {
                    if (c == '"') {
                        if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                            current.append('"');
                            i++;
                        } else {
                            quoted = false;
                        }
                    } else {
                        current.append(c);
                    }
                } else if (c == '"') {
                    quoted = true;
                } else if (c == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
            fields.add(current.toString());
            return fields;
        }
    }
}
