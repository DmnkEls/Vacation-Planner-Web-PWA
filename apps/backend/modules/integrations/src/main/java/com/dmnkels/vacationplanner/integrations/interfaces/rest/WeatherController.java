package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.weather.ClimateService;
import com.dmnkels.vacationplanner.integrations.weather.DailyForecastService;
import com.dmnkels.vacationplanner.integrations.weather.WeatherResponse;
import com.dmnkels.vacationplanner.integrations.weather.WeatherEstimateService;
import com.dmnkels.vacationplanner.integrations.weather.WeatherService;
import com.dmnkels.vacationplanner.integrations.weather.WeatherUnavailableException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** Wetter von Open-Meteo – nur das Backend fragt den Dienst an (ADR-0015). */
@RestController
@RequestMapping("/api/v1/weather")
public class WeatherController {

    private final WeatherService service;
    private final DailyForecastService dailyService;
    private final ClimateService climateService;
    private final WeatherEstimateService estimateService;

    public WeatherController(WeatherService service, DailyForecastService dailyService, ClimateService climateService,
                             WeatherEstimateService estimateService) {
        this.service = service;
        this.dailyService = dailyService;
        this.climateService = climateService;
        this.estimateService = estimateService;
    }

    @GetMapping
    public Map<String, Object> current(@RequestParam double lat, @RequestParam double lon) {
        WeatherResponse w = service.current(lat, lon);
        WeatherResponse.Current c = w.current();
        return Map.of(
                "lat", w.latitude(),
                "lon", w.longitude(),
                "temperatureC", c.temperature(),
                "windSpeedKmh", c.windspeed(),
                "weatherCode", c.weathercode()
        );
    }

    /**
     * Tagesvorhersage für einen Zeitraum (#25). Tage ohne Vorhersage fehlen in der Liste; {@code fetchedAt} und
     * {@code stale} sagen, wie aktuell die Werte sind. {@code refresh=true} umgeht den 15-Minuten-Cache.
     */
    @GetMapping("/daily")
    public DailyForecastService.Result daily(@RequestParam double lat,
                                             @RequestParam double lon,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                                             @RequestParam(defaultValue = "false") boolean refresh) {
        return dailyService.daily(lat, lon, start, end, refresh);
    }

    /** Klimatische Mittelwerte (dieselben Tage der letzten Jahre) als Orientierung ohne Vorhersage (#25). */
    @GetMapping("/climate")
    public ClimateService.Result climate(@RequestParam double lat,
                                         @RequestParam double lon,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return climateService.normals(lat, lon, start, end);
    }

    /** Schätzung je Tag aus Vorjahren für Tage ohne Vorhersage (#130); höchstens 62 Tage. Keine Vorhersage! */
    @GetMapping("/estimate")
    public WeatherEstimateService.Estimates estimate(@RequestParam double lat,
                                                  @RequestParam double lon,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return estimateService.estimates(lat, lon, start, end);
    }

    /** Kein Dienst und kein alter Stand: Hinweis statt Fehlerseite (ADR-0011: ProblemDetail). */
    @ExceptionHandler(WeatherUnavailableException.class)
    public ProblemDetail unavailable(WeatherUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "weather_unavailable");
        return problem;
    }
}
