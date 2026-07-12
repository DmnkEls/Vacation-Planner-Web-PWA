package com.dmnkels.vacationplanner.collaboration.interfaces;

import com.dmnkels.vacationplanner.collaboration.application.ParticipantService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Event-getriebene Seam: beim TripCreated-Event (über NATS) wird automatisch der
 * Organisator als OWNER-Teilnehmer angelegt. Demonstriert die Entkopplung der
 * Module über Events (collaboration kennt trips nicht direkt).
 */
@Component
public class CollaborationNatsSubscriber {

    private static final Logger log = LoggerFactory.getLogger(CollaborationNatsSubscriber.class);

    private final Connection connection;
    private final ParticipantService participants;
    private final ObjectMapper objectMapper;

    public CollaborationNatsSubscriber(Connection connection, ParticipantService participants) {
        this.connection = connection;
        this.participants = participants;
        this.objectMapper = new ObjectMapper();
    }

    @PostConstruct
    void subscribe() {
        Dispatcher dispatcher = connection.createDispatcher(this::handle);
        dispatcher.subscribe("vacation.events.TripCreated");
        log.info("[COLLAB] Subscriber aktiv für 'vacation.events.TripCreated'");
    }

    private void handle(io.nats.client.Message msg) {
        try {
            JsonNode node = objectMapper.readTree(new String(msg.getData(), StandardCharsets.UTF_8));
            UUID tripId = UUID.fromString(node.get("tripId").asText());
            UUID organizerId = UUID.fromString(node.get("organizerId").asText());
            participants.addOwner(tripId, organizerId);
            log.info("[COLLAB] Owner-Teilnehmer angelegt: trip={} user={}", tripId, organizerId);
        } catch (Exception e) {
            log.warn("[COLLAB] TripCreated konnte nicht verarbeitet werden: {}", e.getMessage());
        }
    }
}
