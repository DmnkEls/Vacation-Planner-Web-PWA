package com.dmnkels.vacationplanner.integrations.weather;

import com.dmnkels.vacationplanner.integrations.weather.WeatherResponse.Current;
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
}
