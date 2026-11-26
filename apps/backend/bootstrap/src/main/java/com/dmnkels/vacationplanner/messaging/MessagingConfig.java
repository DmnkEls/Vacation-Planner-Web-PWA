package com.dmnkels.vacationplanner.messaging;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Aktiviert den Scheduler, auf dem der {@link OutboxRelay} periodisch läuft.
 * Die Zustellung selbst erfolgt prozessintern über den {@link LocalEventPublisher} (ADR-0014).
 */
@Configuration
@EnableScheduling
public class MessagingConfig {
}
