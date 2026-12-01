package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Das Anwendungsschlüsselpaar für Web Push (Tabelle {@code push_keys}, #28): genau eine Zeile, {@code id = 1}. */
@Entity
@Table(name = "push_keys", schema = "notifications")
public class PushKeyEntity {

    public static final short SINGLETON_ID = 1;

    @Id
    private Short id;

    @Column(length = 255)
    private String publicKey;

    @Column(length = 255)
    private String privateKey;

    private Instant createdAt;

    public PushKeyEntity() {
    }

    public PushKeyEntity(Short id, String publicKey, String privateKey, Instant createdAt) {
        this.id = id;
        this.publicKey = publicKey;
        this.privateKey = privateKey;
        this.createdAt = createdAt;
    }

    public Short getId() { return id; }
    public String getPublicKey() { return publicKey; }
    public String getPrivateKey() { return privateKey; }
    public Instant getCreatedAt() { return createdAt; }
}
