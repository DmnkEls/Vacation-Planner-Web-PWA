package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.exchange.ExchangeRateService;
import com.dmnkels.vacationplanner.integrations.exchange.ExchangeRatesUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tageskurs als Vorschlag für die Kursfelder (#110): `GET /api/v1/exchange-rates?from=JPY&to=EUR`
 * → 1 JPY = {@code rate} EUR. Unbekannte Währung: 422; EZB aus und kein früherer Stand: 503.
 */
@RestController
@RequestMapping("/api/v1/exchange-rates")
public class ExchangeRateController {

    private final ExchangeRateService service;

    public ExchangeRateController(ExchangeRateService service) {
        this.service = service;
    }

    @GetMapping
    public ExchangeRateService.Rate rate(@RequestParam String from, @RequestParam String to) {
        return service.rate(from, to);
    }

    @ExceptionHandler(ExchangeRatesUnavailableException.class)
    public ProblemDetail unavailable(ExchangeRatesUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "exchange_rates_unavailable");
        return problem;
    }
}
