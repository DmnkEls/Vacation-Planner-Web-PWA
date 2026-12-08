package com.dmnkels.vacationplanner.integrations.llm;

import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Anbindung an Ollama über Spring AI (#46). Eigene {@link OllamaApi} statt der automatischen, damit lange Zeitlimits
 * gelten: Auf dem NAS braucht eine Antwort Minuten. Spring AIs Ollama-Konfiguration nutzt diese Bean.
 */
@Configuration
public class LlmConfiguration {

    @Bean
    OllamaApi ollamaApi(@Value("${app.llm.url:http://ollama:11434}") String url,
                        @Value("${app.llm.timeout-minutes:240}") int timeoutMinutes) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofMinutes(timeoutMinutes));
        return OllamaApi.builder().baseUrl(url).restClientBuilder(RestClient.builder().requestFactory(factory)).build();
    }
}
