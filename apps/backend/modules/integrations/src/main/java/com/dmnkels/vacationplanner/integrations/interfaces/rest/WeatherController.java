package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.weather.WeatherResponse;
import com.dmnkels.vacationplanner.integrations.weather.WeatherResponse.Current;
import com.dmnkels.vacationplanner.integrations.weather.WeatherService;
import com.dmnkels.vacationplanner.integrations.weather.WeatherUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/weather")
public class WeatherController {

    private final WeatherService service;

    public WeatherController(WeatherService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> current(@RequestParam double lat, @RequestParam double lon) {
        WeatherResponse w = service.current(lat, lon);
        Current c = w.current();
        return Map.of(
                "lat", w.latitude(),
                "lon", w.longitude(),
                "temperatureC", c.temperature(),
                "windSpeedKmh", c.windspeed(),
                "weatherCode", c.weathercode());
    }

    @ExceptionHandler(WeatherUnavailableException.class)
    public ResponseEntity<Map<String, String>> unavailable(WeatherUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "weather_unavailable", "message", ex.getMessage()));
    }
}
