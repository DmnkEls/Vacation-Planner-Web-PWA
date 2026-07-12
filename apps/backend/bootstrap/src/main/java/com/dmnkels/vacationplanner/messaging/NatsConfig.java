package com.dmnkels.vacationplanner.messaging;

import io.nats.client.Connection;
import io.nats.client.JetStreamManagement;
import io.nats.client.Nats;
import io.nats.client.api.StreamConfiguration;
import io.nats.client.api.StreamInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;

/**
 * NATS-Verbindung + JetStream-Stream „VACATION" (Subject vacation.>) einmalig anlegen.
 * Verbindungsaufbau erfolgt beim App-Start (fail-fast, wenn NATS nicht erreichbar).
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
        Connection nc = Nats.connect(url);
        ensureStream(nc);
        return nc;
    }

    private void ensureStream(Connection nc) throws Exception {
        JetStreamManagement jsm = nc.jetStreamManagement();
        StreamConfiguration config = StreamConfiguration.builder()
                .name(stream)
                .subjects(streamSubjects.split(","))
                .storageType(io.nats.client.api.StorageType.Memory)
                .build();
        try {
            StreamInfo info = jsm.addStream(config);
            log.info("JetStream '{}' angelegt: {}", stream, info.getConfiguration().getSubjects());
        } catch (Exception existing) {
            log.info("JetStream '{}' existiert bereits – aktualisiere Subject", stream);
            jsm.updateStream(config);
        }
    }
}
