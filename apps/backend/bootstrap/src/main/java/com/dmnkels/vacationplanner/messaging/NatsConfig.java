package com.dmnkels.vacationplanner.messaging;

import io.nats.client.Connection;
import io.nats.client.JetStreamManagement;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.nats.client.api.RetentionPolicy;
import io.nats.client.api.StorageType;
import io.nats.client.api.StreamConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;

/**
 * NATS-Verbindung + JetStream-Stream „VACATION" (Subject vacation.>) einmalig anlegen.
 * Verbindungsaufbau erfolgt beim App-Start (fail-fast, wenn NATS nicht erreichbar); danach
 * verbindet sich der Client bei Ausfällen unbegrenzt neu (ADR-0010).
 */
@Configuration
@EnableScheduling
@ConfigurationProperties(prefix = "app.nats")
public class NatsConfig {

    private static final Logger log = LoggerFactory.getLogger(NatsConfig.class);

    private String url = "nats://localhost:4222";
    private String stream = "VACATION";
    private String streamSubjects = "vacation.>";

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getStream() { return stream; }
    public void setStream(String stream) { this.stream = stream; }
    public String getStreamSubjects() { return streamSubjects; }
    public void setStreamSubjects(String streamSubjects) { this.streamSubjects = streamSubjects; }

    @Bean(destroyMethod = "close")
    public Connection natsConnection() throws Exception {
        log.info("Verbinde mit NATS unter {}", url);
        Options options = new Options.Builder()
                .server(url)
                .maxReconnects(-1)
                .reconnectWait(Duration.ofSeconds(2))
                .build();
        Connection nc = Nats.connect(options);
        ensureStream(nc);
        return nc;
    }

    private void ensureStream(Connection nc) throws Exception {
        JetStreamManagement jsm = nc.jetStreamManagement();
        StreamConfiguration config = StreamConfiguration.builder()
                .name(stream)
                .subjects(streamSubjects.split(","))
                // File statt Memory: Events überleben einen NATS-Neustart
                .storageType(StorageType.File)
                .retentionPolicy(RetentionPolicy.Limits)
                .maxAge(Duration.ofDays(7))
                // Dedup anhand Nats-Msg-Id: ein erneut gesendetes Outbox-Event wird verworfen
                .duplicateWindow(Duration.ofMinutes(30))
                .build();
        try {
            jsm.addStream(config);
            log.info("JetStream '{}' angelegt (File-Storage)", stream);
        } catch (Exception existing) {
            try {
                jsm.updateStream(config);
                log.info("JetStream '{}' aktualisiert", stream);
            } catch (Exception e) {
                // z. B. alter Stream mit Memory-Storage: der Storage-Typ ist unveränderlich.
                // Lösung: Stream einmal löschen (siehe docs/runbooks/messaging.md).
                log.warn("JetStream '{}' existiert und konnte nicht angepasst werden: {}", stream, e.getMessage());
            }
        }
    }
}
