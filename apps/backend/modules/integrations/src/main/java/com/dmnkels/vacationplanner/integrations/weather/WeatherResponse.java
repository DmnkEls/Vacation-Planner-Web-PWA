package com.dmnkels.vacationplanner.integrations.weather;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Antwortmodell für den Open-Meteo current-weather-Endpoint (Auszug). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WeatherResponse(
        double latitude,
        double longitude,
        Current current) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Current(
            @JsonProperty("temperature_2m") double temperature,
            @JsonProperty("wind_speed_10m") double windspeed,
            @JsonProperty("weather_code") int weathercode) {
    }
}
