package com.dmnkels.vacationplanner.integrations.weather;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Adapter für Open-Meteo (https://open-meteo.com) – kostenlos, kein API-Key.
 * Ruft den current-weather-Endpoint auf und liefert Temperatur + Windgeschwindigkeit.
 */
@Service
public class WeatherService {

    private final RestClient client;

    public WeatherService(@Value("${app.integrations.open-meteo.base-url:https://api.open-meteo.com}") String baseUrl) {
        this.client = RestClient.builder().baseUrl(baseUrl).build();
    }

    public WeatherResponse current(double lat, double lon) {
        return client.get()
                .uri(uri -> uri.path("/v1/forecast")
                        .queryParam("latitude", lat)
                        .queryParam("longitude", lon)
                        .queryParam("current", "temperature_2m,wind_speed_10m,weather_code")
                        .build())
                .retrieve()
                .body(WeatherResponse.class);
    }
}
